package br.com.hackapel.antes;

import br.com.hackapel.dados.Estatistica;
import br.com.hackapel.dados.Evento;
import br.com.hackapel.dados.LeitorEventos;
import br.com.hackapel.enchente.EnchentePropriedades;
import br.com.hackapel.previsao.Faixa;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * O MODELO TREINADO na tela: XGBoost que prevê quantas CASAS SERÃO DANIFICADAS OU DESTRUÍDAS numa
 * inundação em Pelotas, a partir da chuva prevista, do mês e do histórico de desastres do município.
 *
 * Treinado com os 4.706 desastres do Brasil que têm clima do INMET (Atlas Digital de Desastres), com a
 * regra de monotonia (mais chuva = mais casas; ver ModeloAntes). O alvo é o que o Atlas registra:
 * casas danificadas + destruídas, ou seja, DANO (casa que precisa de reparo e de reposição de
 * colchão, roupa de cama, limpeza). As casas com água na porta (exposição) vêm do nível da água
 * (enchente.PrevisaoPelaAgua). Cada modelo no seu papel.
 *
 * Faixa (mínimo e máximo): os erros do modelo em eventos que ele NÃO viu no treino (validação cruzada
 * de 5 partes) dão os quantis de 10% e 90%. "Faixa de 10–90%" = em 8 de cada 10 eventos passados, o
 * valor real caiu dentro dela.
 *
 * O treino roda uma vez, quando o servidor sobe (alguns segundos).
 */
@Component
public class PrevisaoDanos {

    private static final Logger log = LoggerFactory.getLogger(PrevisaoDanos.class);

    static final String TIPO = "inundacao";
    static final String REGIAO = "Sul";
    static final String COD_IBGE_PELOTAS = "4314407";
    static final int PARTES = 5;
    static final long SEMENTE = 42L;
    static final int QUANTOS_PARECIDOS = 3;

    /** Um desastre passado parecido (mesmo tipo, Sul, população e chuva próximas). */
    public record EventoParecido(String municipio, String uf, LocalDate data, int casas, double chuva3dMm) {
    }

    /**
     * @param casas     casas danificadas ou destruídas previstas (valor central)
     * @param casasMin  quantil de 10% do erro
     * @param casasMax  quantil de 90% do erro
     * @param chuva3dMm chuva usada na previsão (a prevista pelo gestor)
     */
    public record Danos(int casas, int casasMin, int casasMax, double chuva3dMm, List<EventoParecido> eventosParecidos) {
    }

    private final MontadorEntradasAntes montador = new MontadorEntradasAntes(true);
    private final HistoricoMunicipio historico;
    private final ModeloAntes modelo;
    private final double q10;
    private final double q90;
    private final double rajadaTipica;
    private final int populacao;
    private final List<EventoClima> inundacoesSul;

    public PrevisaoDanos(LeitorEventos leitor,
                         @Value("${antes.arquivo-eventos-clima:dados/gerados/eventos_com_clima.csv}") String arquivoClima,
                         EnchentePropriedades config) {
        long inicio = System.currentTimeMillis();
        List<Evento> base = leitor.todos();
        List<EventoClima> eventos = LeitorEventosClima.ler(Path.of(arquivoClima));
        this.historico = new HistoricoMunicipio(base);
        this.populacao = config.familias().populacao();

        int n = eventos.size();
        double[][] x = new double[n][];
        double[] y = new double[n];
        for (int i = 0; i < n; i++) {
            EventoClima e = eventos.get(i);
            // Histórico só com eventos ANTERIORES ao evento (sem olhar o futuro).
            x[i] = montador.vetor(e, historico.antesDe(e.codIbge(), e.data()));
            y[i] = Math.log1p(e.casas());
        }
        this.modelo = ModeloAntes.treinar(montador.nomes(), x, y);

        // Erros honestos: cada evento previsto por um modelo que não o viu no treino.
        double[] residuos = new double[n];
        for (List<Integer> teste : CompararModelosAntes.grupos(n, PARTES, SEMENTE)) {
            List<Integer> treino = new ArrayList<>();
            java.util.Set<Integer> fora = new java.util.HashSet<>(teste);
            for (int i = 0; i < n; i++) if (!fora.contains(i)) treino.add(i);
            ModeloAntes parcial = ModeloAntes.treinar(montador.nomes(),
                    treino.stream().map(i -> x[i]).toArray(double[][]::new),
                    treino.stream().mapToDouble(i -> y[i]).toArray());
            for (int i : teste) residuos[i] = y[i] - parcial.preverLog(x[i]);
        }
        this.q10 = Estatistica.quantil(residuos, Faixa.QUANTIL_INFERIOR);
        this.q90 = Estatistica.quantil(residuos, Faixa.QUANTIL_SUPERIOR);

        this.inundacoesSul = eventos.stream().filter(e -> TIPO.equals(e.tipo()) && REGIAO.equals(e.regiao())).toList();
        // O gestor não informa vento: usa a rajada típica das inundações do Sul (mediana).
        this.rajadaTipica = Estatistica.mediana(inundacoesSul.stream().mapToDouble(EventoClima::rajadaMax).toArray());
        log.info("XGBoost de danos treinado com {} eventos em {} ms (faixa 10–90%: erro em log de {} a {}).",
                n, System.currentTimeMillis() - inicio, String.format("%.2f", q10), String.format("%.2f", q90));
    }

    /** Casas danificadas previstas para uma inundação em Pelotas nesta data, com esta chuva (mm em 3 dias). */
    public Danos prever(LocalDate data, Double chuvaPrevistaMm) {
        double chuva3d = chuvaPrevistaMm == null ? 0 : Math.max(0, chuvaPrevistaMm);
        HistoricoMunicipio.Historico h = historico.antesDe(COD_IBGE_PELOTAS, data);
        // Chuva do dia = um terço dos 3 dias (o gestor informa o total previsto).
        double[] entrada = montador.vetor(TIPO, REGIAO, data.getMonthValue(), populacao, h, chuva3d / 3, chuva3d,
                rajadaTipica);
        Faixa f = Faixa.de(modelo.preverLog(entrada), q10, q90);
        return new Danos((int) f.previsto(), (int) f.minimo(), (int) f.maximo(), chuva3d, parecidos(chuva3d));
    }

    /** Inundações do Sul mais parecidas: população próxima da de Pelotas e chuva próxima da prevista. */
    List<EventoParecido> parecidos(double chuva3d) {
        double logPop = Math.log1p(populacao);
        return inundacoesSul.stream()
                .sorted(Comparator.comparingDouble(e ->
                        Math.abs(Math.log1p(e.populacao()) - logPop) + Math.abs(e.chuva3d() - chuva3d) / 50.0))
                .limit(QUANTOS_PARECIDOS)
                .map(e -> new EventoParecido(e.municipio(), e.uf(), e.data(), e.casas(), e.chuva3d()))
                .toList();
    }
}

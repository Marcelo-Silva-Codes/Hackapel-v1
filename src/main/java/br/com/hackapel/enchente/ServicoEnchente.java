package br.com.hackapel.enchente;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Monta o plano de resposta de cada cenário de enchente em Pelotas.
 *
 * Calibração com 2024 (os únicos números reais de pessoas e compras que temos):
 *   fator = casas do cenário ÷ 10.680 casas alagadas em 2024;
 *   pessoas e materiais = valor de 2024 × fator, arredondado para CIMA (não falta).
 * Hipótese: as necessidades crescem na mesma proporção das casas atingidas. É uma aproximação:
 * por isso igual_2024 é marcado como "dados reais" e os outros como "estimativa proporcional a 2024".
 */
@Service
public class ServicoEnchente {

    static final String BASE_REAL = "dados reais";
    static final String BASE_ESTIMATIVA = "estimativa proporcional a 2024";

    /** Só escolas servem de abrigo (salas, banheiros, cozinha). */
    static final Set<String> TIPOS_ABRIGO = Set.of("Escola municipal", "Escola estadual");
    static final String FORA_DAS_COTAS = "nenhuma";
    static final int MICRORREGIOES_NA_RESPOSTA = 10;

    private final DadosEnchente dados;
    private final EnchentePropriedades config;

    public ServicoEnchente(DadosEnchente dados, EnchentePropriedades config) {
        this.dados = dados;
        this.config = config;
    }

    public List<RespostaCenario.Resumo> listar() {
        return dados.cenarios().stream()
                .map(c -> new RespostaCenario.Resumo(c.id(), c.nome(), c.casas(), c.dentroDique(), c.foraDique()))
                .toList();
    }

    public RespostaCenario detalhar(String id) {
        DadosEnchente.Cenario c = dados.cenarios().stream().filter(x -> x.id().equals(id)).findFirst()
                .orElseThrow(() -> new CenarioNaoEncontradoException(id,
                        dados.cenarios().stream().map(DadosEnchente.Cenario::id).toList()));

        EnchentePropriedades.Referencia ref = config.referencia();
        int casas = c.casas();
        boolean real = RegrasCenario.IGUAL_2024.equals(id);

        RespostaCenario.Pessoas pessoas = new RespostaCenario.Pessoas(
                escalar(ref.pessoasEmAbrigos(), casas, ref.casas()),
                escalar(ref.pessoasForaDeCasa(), casas, ref.casas()),
                escalar(ref.familiasAtingidas(), casas, ref.casas()));

        List<RespostaCenario.MaterialCenario> materiais = config.materiais().stream()
                .map(m -> new RespostaCenario.MaterialCenario(m.categoria(), m.material(),
                        escalar(m.quantidade(), casas, ref.casas()), m.unidade()))
                .toList();

        List<String> fontes = new ArrayList<>(config.fontes());
        fontes.add(real
                ? "Cenário igual a 2024: pessoas e materiais são os números reais de 2024."
                : String.format(java.util.Locale.of("pt", "BR"), "Pessoas e materiais = 2024 × %.4f (%d ÷ %d casas), "
                + "arredondado para cima. Supõe que as necessidades crescem na proporção das casas atingidas.",
                fator(casas, ref.casas()), casas, ref.casas()));

        double fatorArredondado = Math.round(fator(casas, ref.casas()) * 10_000) / 10_000.0; // só para exibir
        return new RespostaCenario(c.id(), c.nome(), real ? BASE_REAL : BASE_ESTIMATIVA, fatorArredondado,
                new RespostaCenario.Casas(casas, c.dentroDique(), c.foraDique(), c.semCota()),
                pessoas, microrregioes(id), equipamentosAtingidos(id), abrigosCandidatos(id), materiais, fontes);
    }

    /** Fator de escala: casas do cenário ÷ casas de 2024. */
    static double fator(int casasCenario, int casasReferencia) {
        return (double) casasCenario / casasReferencia;
    }

    /**
     * valor2024 × casasCenario ÷ casasReferencia, arredondado para cima.
     * Conta feita com inteiros (sem vírgula flutuante), para igual_2024 devolver exatamente o valor de 2024.
     */
    static long escalar(long valor2024, int casasCenario, int casasReferencia) {
        long numerador = valor2024 * casasCenario;
        return (numerador + casasReferencia - 1) / casasReferencia;
    }

    /** As microrregiões com mais casas atingidas no cenário (só as que têm casas). */
    List<RespostaCenario.MicrorregiaoAtingida> microrregioes(String id) {
        return dados.microrregioes().stream()
                .filter(m -> m.casasPorCenario().get(id) > 0)
                .sorted(Comparator.comparingInt((DadosEnchente.Microrregiao m) -> m.casasPorCenario().get(id)).reversed())
                .limit(MICRORREGIOES_NA_RESPOSTA)
                .map(m -> new RespostaCenario.MicrorregiaoAtingida(m.nome(), m.casasPorCenario().get(id)))
                .toList();
    }

    List<RespostaCenario.EquipamentoAtingido> equipamentosAtingidos(String id) {
        return dados.equipamentos().stream()
                .filter(e -> RegrasCenario.atinge(id, e.faixaCota(), e.local(), e.alagadoEm2024()))
                .map(e -> new RespostaCenario.EquipamentoAtingido(e.tipo(), e.nome(), e.faixaCota(), e.alagadoEm2024()))
                .toList();
    }

    /**
     * Abrigos candidatos: escolas municipais e estaduais FORA da área abaixo de 4 m (seguras mesmo
     * se o dique falhar), ordenadas pela distância até o centro mais próximo entre as microrregiões
     * mais atingidas do cenário. Assim o abrigo fica perto de quem precisa sair de casa.
     */
    List<RespostaCenario.AbrigoCandidato> abrigosCandidatos(String id) {
        List<DadosEnchente.Microrregiao> referencias = dados.microrregioes().stream()
                .filter(m -> m.latitude() != null && m.casasPorCenario().get(id) > 0)
                .sorted(Comparator.comparingInt((DadosEnchente.Microrregiao m) -> m.casasPorCenario().get(id)).reversed())
                .limit(config.abrigos().microrregioesReferencia())
                .toList();
        if (referencias.isEmpty()) {
            return List.of();
        }
        return dados.equipamentos().stream()
                .filter(e -> TIPOS_ABRIGO.contains(e.tipo()) && FORA_DAS_COTAS.equals(e.faixaCota()))
                .map(e -> new RespostaCenario.AbrigoCandidato(e.nome(), e.tipo(), e.endereco(),
                        Math.round(10 * referencias.stream()
                                .mapToDouble(m -> distanciaKm(e.latitude(), e.longitude(), m.latitude(), m.longitude()))
                                .min().orElseThrow()) / 10.0))
                .sorted(Comparator.comparingDouble(RespostaCenario.AbrigoCandidato::distanciaKm)
                        .thenComparing(RespostaCenario.AbrigoCandidato::nome))
                .limit(config.abrigos().quantidade())
                .toList();
    }

    /** Haversine: distância em km entre dois pontos na superfície da Terra. */
    static double distanciaKm(double lat1, double lon1, double lat2, double lon2) {
        double p1 = Math.toRadians(lat1);
        double p2 = Math.toRadians(lat2);
        double dp = p2 - p1;
        double dl = Math.toRadians(lon2 - lon1);
        double a = Math.pow(Math.sin(dp / 2), 2) + Math.cos(p1) * Math.cos(p2) * Math.pow(Math.sin(dl / 2), 2);
        return 2 * 6371.0 * Math.asin(Math.sqrt(a));
    }
}

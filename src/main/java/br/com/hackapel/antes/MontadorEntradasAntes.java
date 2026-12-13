package br.com.hackapel.antes;

import br.com.hackapel.previsao.MontadorEntradas;

import java.util.ArrayList;
import java.util.List;

/**
 * Entradas do modelo "ANTES do evento": só o que o gestor sabe quando recebe a previsão do tempo.
 *
 *   - tipo e região (0/1 para cada um, exceto a referência: enxurrada e Sul);
 *   - mês (1 a 12): chuva e vento têm época do ano;
 *   - log(1 + população): município maior tem mais casas para serem atingidas;
 *   - histórico do município (só eventos anteriores): média de log(1+casas), log(1 + nº de eventos)
 *     e se tem histórico;
 *   - com clima: chuva do dia, chuva de 3 dias e rajada máxima.
 *
 * NÃO entram desalojados, desabrigados nem status "reconhecido": nada disso se sabe antes do evento.
 *
 * As árvores do Gradient Boosting não precisam de log nem de categoria de referência, mas usamos a
 * mesma forma do modelo linear para as entradas ficarem comparáveis e fáceis de explicar.
 */
public final class MontadorEntradasAntes {

    private final boolean comClima;
    private final List<String> nomes;

    public MontadorEntradasAntes(boolean comClima) {
        this.comClima = comClima;
        List<String> n = new ArrayList<>();
        MontadorEntradas.TIPOS.subList(1, MontadorEntradas.TIPOS.size()).forEach(t -> n.add("tipo=" + t));
        MontadorEntradas.REGIOES.subList(1, MontadorEntradas.REGIOES.size()).forEach(r -> n.add("regiao=" + r));
        n.add("mes");
        n.add("log(1+populacao)");
        n.add("historico_media_log_casas");
        n.add("historico_log(1+eventos)");
        n.add("tem_historico");
        if (comClima) {
            n.add("chuva_dia_mm");
            n.add("chuva_3d_mm");
            n.add("rajada_max_ms");
        }
        this.nomes = List.copyOf(n);
    }

    public List<String> nomes() {
        return nomes;
    }

    public boolean comClima() {
        return comClima;
    }

    /** Entradas de um evento da base (o histórico vem calculado de fora, só com o passado). */
    public double[] vetor(EventoClima e, HistoricoMunicipio.Historico h) {
        return vetor(e.tipo(), e.regiao(), e.data().getMonthValue(), e.populacao(), h,
                e.chuvaDia(), e.chuva3d(), e.rajadaMax());
    }

    /** Entradas de um evento previsto (gestor). Os valores de clima são ignorados se comClima = false. */
    public double[] vetor(String tipo, String regiao, int mes, int populacao, HistoricoMunicipio.Historico h,
                          double chuvaDia, double chuva3d, double rajadaMax) {
        String tipoOk = MontadorEntradas.tipoCanonico(tipo)
                .orElseThrow(() -> new IllegalArgumentException("Tipo inválido: " + tipo));
        String regiaoOk = MontadorEntradas.regiaoCanonica(regiao)
                .orElseThrow(() -> new IllegalArgumentException("Região inválida: " + regiao));
        double[] x = new double[nomes.size()];
        int i = 0;
        for (String t : MontadorEntradas.TIPOS.subList(1, MontadorEntradas.TIPOS.size())) {
            x[i++] = t.equals(tipoOk) ? 1 : 0;
        }
        for (String r : MontadorEntradas.REGIOES.subList(1, MontadorEntradas.REGIOES.size())) {
            x[i++] = r.equals(regiaoOk) ? 1 : 0;
        }
        x[i++] = mes;
        x[i++] = Math.log1p(populacao);
        x[i++] = h.media();
        x[i++] = Math.log1p(h.quantidade());
        x[i++] = h.temHistorico() ? 1 : 0;
        if (comClima) {
            x[i++] = chuvaDia;
            x[i++] = chuva3d;
            x[i++] = rajadaMax;
        }
        return x;
    }
}

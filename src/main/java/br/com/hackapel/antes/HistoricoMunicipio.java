package br.com.hackapel.antes;

import br.com.hackapel.dados.Evento;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Histórico de desastres de um município, calculado SÓ com eventos ANTERIORES a uma data.
 *
 * Por que "só anteriores"? No uso real, o gestor está antes do evento: ele conhece o passado do
 * município, mas não o próprio evento nem o que vem depois. Se o treino usasse eventos futuros
 * (ou o próprio evento) para calcular o histórico, o modelo "colaria" a resposta e a validação
 * mostraria um acerto que não existe na prática (vazamento de dados).
 *
 * Para um evento do município X na data D:
 *   - eventos considerados: os de X com data ESTRITAMENTE menor que D
 *     (outro evento do mesmo dia também fica de fora: não se sabe a ordem dentro do dia);
 *   - media = média de log(1 + casas) desses eventos;
 *   - quantidade = quantos são;
 *   - temHistorico = se há pelo menos um.
 * Sem histórico, a média vira a média geral de TODOS os municípios, também só com datas < D.
 *
 * Usa a base completa do Atlas (15.682 eventos, desde 1991), não só os que têm clima.
 */
public final class HistoricoMunicipio {

    /** Resultado para um município numa data. */
    public record Historico(double media, int quantidade, boolean temHistorico) {
    }

    /** Datas ordenadas e somas acumuladas de log1p(casas), para responder rápido a "antes de D". */
    private record Serie(LocalDate[] datas, double[] somaAcumulada) {

        static Serie de(List<Evento> eventos) {
            List<Evento> ordenados = new ArrayList<>(eventos);
            ordenados.sort(Comparator.comparing(Evento::data));
            LocalDate[] datas = new LocalDate[ordenados.size()];
            double[] soma = new double[ordenados.size() + 1]; // soma[i] = soma dos i primeiros
            for (int i = 0; i < ordenados.size(); i++) {
                datas[i] = ordenados.get(i).data();
                soma[i + 1] = soma[i] + Math.log1p(ordenados.get(i).casas());
            }
            return new Serie(datas, soma);
        }

        /** Quantos eventos têm data estritamente anterior a d (busca binária). */
        int anterioresA(LocalDate d) {
            int pos = Collections.binarySearch(java.util.Arrays.asList(datas), d);
            if (pos < 0) {
                return -pos - 1;          // ponto de inserção = quantos são menores
            }
            while (pos > 0 && datas[pos - 1].equals(d)) {
                pos--;                    // volta até o primeiro evento da mesma data
            }
            return pos;
        }
    }

    private final Map<String, Serie> porMunicipio = new HashMap<>();
    private final Serie geral;

    public HistoricoMunicipio(List<Evento> todos) {
        Map<String, List<Evento>> agrupados = new HashMap<>();
        for (Evento e : todos) {
            agrupados.computeIfAbsent(e.codIbge(), c -> new ArrayList<>()).add(e);
        }
        agrupados.forEach((cod, lista) -> porMunicipio.put(cod, Serie.de(lista)));
        this.geral = Serie.de(todos);
    }

    /** Histórico do município codIbge com eventos de data estritamente anterior a data. */
    public Historico antesDe(String codIbge, LocalDate data) {
        Serie serie = porMunicipio.get(codIbge);
        int n = serie == null ? 0 : serie.anterioresA(data);
        if (n > 0) {
            return new Historico(serie.somaAcumulada()[n] / n, n, true);
        }
        int nGeral = geral.anterioresA(data);
        double mediaGeral = nGeral == 0 ? 0 : geral.somaAcumulada()[nGeral] / nGeral;
        return new Historico(mediaGeral, 0, false);
    }
}

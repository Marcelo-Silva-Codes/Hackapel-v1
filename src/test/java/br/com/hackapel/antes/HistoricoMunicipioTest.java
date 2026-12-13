package br.com.hackapel.antes;

import br.com.hackapel.dados.Evento;
import br.com.hackapel.dados.LeitorEventos;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * Garante que o histórico do município NUNCA usa o próprio evento nem eventos posteriores
 * (nem outro evento do mesmo dia). Se usasse, a validação do modelo "antes" seria otimista
 * demais: o modelo estaria vendo o futuro.
 */
class HistoricoMunicipioTest {

    private static Evento evento(String cod, String data, int casas) {
        return new Evento(LocalDate.parse(data), "Cidade " + cod, "RS", "Sul", cod, "vendaval", "Registro",
                0, 0, casas, 0, 0);
    }

    // Cidade A: 4 eventos (dois no mesmo dia). Cidade B: 1 evento mais antigo.
    // casas 9, 99, 999, 9999 -> log(1+casas) = ln 10, ln 100, ln 1000, ln 10000.
    private final List<Evento> base = List.of(
            evento("A", "2020-01-01", 9),
            evento("A", "2020-06-01", 99),
            evento("A", "2020-06-01", 999),
            evento("A", "2021-01-01", 9999),
            evento("B", "2019-01-01", 1));
    private final HistoricoMunicipio historico = new HistoricoMunicipio(base);

    @Test
    void usaSoEventosDeDataEstritamenteAnterior() {
        HistoricoMunicipio.Historico h = historico.antesDe("A", LocalDate.parse("2020-06-01"));
        // Só o evento de 2020-01-01: os dois de 2020-06-01 (o próprio e o do mesmo dia) ficam de fora.
        assertThat(h.quantidade()).isEqualTo(1);
        assertThat(h.temHistorico()).isTrue();
        assertThat(h.media()).isCloseTo(Math.log(10), within(1e-12));
    }

    @Test
    void naoUsaEventosPosteriores() {
        HistoricoMunicipio.Historico h = historico.antesDe("A", LocalDate.parse("2020-12-31"));
        assertThat(h.quantidade()).isEqualTo(3); // não inclui o de 2021
        assertThat(h.media()).isCloseTo((Math.log(10) + Math.log(100) + Math.log(1000)) / 3, within(1e-12));
    }

    @Test
    void primeiroEventoDoMunicipioUsaMediaGeralTambemSoDoPassado() {
        HistoricoMunicipio.Historico h = historico.antesDe("A", LocalDate.parse("2020-01-01"));
        assertThat(h.temHistorico()).isFalse();
        assertThat(h.quantidade()).isZero();
        // Média geral só com eventos antes de 2020-01-01: apenas o de B (1 casa -> ln 2).
        assertThat(h.media()).isCloseTo(Math.log(2), within(1e-12));
    }

    @Test
    void municipioDesconhecidoEPrimeiraDataDaBase() {
        HistoricoMunicipio.Historico h = historico.antesDe("Z", LocalDate.parse("2018-01-01"));
        assertThat(h.temHistorico()).isFalse();
        assertThat(h.media()).isZero(); // não há nenhum evento antes
    }

    @Test
    void naBaseRealNenhumEventoEntraNoProprioHistorico() {
        // Confere os 15.682 eventos: o histórico de cada um tem exatamente os eventos do mesmo
        // município com data menor (contados "na força bruta", sem a busca binária da classe).
        List<Evento> real = LeitorEventos.ler(Path.of("dados/gerados/eventos_brasil_com_danos.csv"));
        HistoricoMunicipio hReal = new HistoricoMunicipio(real);
        Map<String, List<Evento>> porMunicipio = real.stream().collect(Collectors.groupingBy(Evento::codIbge));

        for (Evento e : real) {
            List<Evento> anteriores = porMunicipio.get(e.codIbge()).stream()
                    .filter(o -> o.data().isBefore(e.data())).toList();
            HistoricoMunicipio.Historico h = hReal.antesDe(e.codIbge(), e.data());
            assertThat(h.quantidade()).as("evento %s", e).isEqualTo(anteriores.size());
            if (!anteriores.isEmpty()) {
                double media = anteriores.stream().mapToDouble(o -> Math.log1p(o.casas())).average().orElseThrow();
                assertThat(h.media()).as("evento %s", e).isCloseTo(media, within(1e-9));
            }
        }
    }
}

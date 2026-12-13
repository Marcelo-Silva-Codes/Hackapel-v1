package br.com.hackapel.antes;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class MontadorEntradasAntesTest {

    private final HistoricoMunicipio.Historico hist = new HistoricoMunicipio.Historico(3.0, 4, true);

    @Test
    void semClimaNaoTemDesalojadosNemClima() {
        MontadorEntradasAntes m = new MontadorEntradasAntes(false);
        // 6 tipos + 4 regiões + mês + população + 3 de histórico = 15
        assertThat(m.nomes()).hasSize(15);
        assertThat(m.nomes()).noneMatch(n -> n.contains("desalojados") || n.contains("desabrigados")
                || n.contains("status") || n.contains("reconhecido"));
        assertThat(m.nomes()).doesNotContain("chuva_dia_mm", "chuva_3d_mm", "rajada_max_ms");
    }

    @Test
    void comClimaAcrescentaAsTresVariaveisNoFim() {
        MontadorEntradasAntes m = new MontadorEntradasAntes(true);
        assertThat(m.nomes()).hasSize(18).endsWith("chuva_dia_mm", "chuva_3d_mm", "rajada_max_ms");
    }

    @Test
    void montaOVetorNaOrdemDosNomes() {
        MontadorEntradasAntes m = new MontadorEntradasAntes(true);
        double[] x = m.vetor("vendaval", "Sul", 5, 343_132, hist, 75, 120, 30);
        assertThat(x[m.nomes().indexOf("tipo=vendaval")]).isEqualTo(1);
        assertThat(x[m.nomes().indexOf("mes")]).isEqualTo(5);
        assertThat(x[m.nomes().indexOf("log(1+populacao)")]).isCloseTo(Math.log1p(343_132), within(1e-12));
        assertThat(x[m.nomes().indexOf("historico_media_log_casas")]).isEqualTo(3.0);
        assertThat(x[m.nomes().indexOf("historico_log(1+eventos)")]).isCloseTo(Math.log1p(4), within(1e-12));
        assertThat(x[m.nomes().indexOf("tem_historico")]).isEqualTo(1);
        assertThat(x[m.nomes().indexOf("rajada_max_ms")]).isEqualTo(30);
    }
}

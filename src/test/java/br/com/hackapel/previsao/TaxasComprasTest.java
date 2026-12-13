package br.com.hackapel.previsao;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

/**
 * Arquivo de exemplo (src/test/resources/eventos_x_compras_exemplo.csv):
 *   - 11 vendavais válidos com 100 casas e 100, 200 ... 1100 telhas -> taxas 1, 2 ... 11 -> mediana 6;
 *   - 2 granizos válidos com 50 casas e 1000, 2000 telhas -> taxas 20 e 40 (poucos eventos);
 *   - 1 granizo com 19 casas (abaixo do mínimo de 20) e 1 vendaval com 9 telhas (abaixo de 10): ficam de fora.
 */
class TaxasComprasTest {

    private final TaxasCompras taxas = new TaxasCompras(Path.of("src/test/resources/eventos_x_compras_exemplo.csv"));

    @Test
    void tipoComEventosSuficientesUsaAPropriaMediana() {
        TaxasCompras.Taxa t = taxas.taxa("telhas", "vendaval");
        assertThat(t.valor()).isCloseTo(6.0, within(1e-9));
        assertThat(t.origem()).isEqualTo("tipo");
        assertThat(t.eventos()).isEqualTo(11);
    }

    @Test
    void tipoComMenosDe10EventosUsaAGeral() {
        // Geral = 11 vendavais (1..11) + 2 granizos (20, 40) = 13 valores -> mediana = 7.
        TaxasCompras.Taxa t = taxas.taxa("telhas", "granizo");
        assertThat(t.origem()).isEqualTo("geral");
        assertThat(t.eventos()).isEqualTo(13);
        assertThat(t.valor()).isCloseTo(7.0, within(1e-9));
    }

    @Test
    void cortesDeCasasEUnidadesTiramEventosPequenos() {
        // O granizo de 19 casas e o vendaval de 9 telhas não entram: 11 + 2 = 13, e não 15.
        assertThat(taxas.eventosPorTipo("telhas")).containsEntry("vendaval", 11).containsEntry("granizo", 2);
    }

    @Test
    void cadaMaterialTemSuaPropriaConta() {
        // Lonas: só 2 eventos com >= 10 lonas (50/100 = 0,5 e 20/50 = 0,4) -> geral, mediana 0,45.
        TaxasCompras.Taxa t = taxas.taxa("lonas", "vendaval");
        assertThat(t.origem()).isEqualTo("geral");
        assertThat(t.eventos()).isEqualTo(2);
        assertThat(t.valor()).isCloseTo(0.45, within(1e-9));
    }

    @Test
    void tipoSemNenhumaCompraUsaAGeral() {
        assertThat(taxas.taxa("telhas", "tornado").origem()).isEqualTo("geral");
    }

    @Test
    void pedirAGeralDevolveOrigemGeral() {
        assertThat(taxas.taxa("telhas", TaxasCompras.GERAL).origem()).isEqualTo("geral");
    }

    @Test
    void materiaisEmOrdemAlfabetica() {
        assertThat(taxas.materiais()).containsExactly("lonas", "telhas");
    }

    @Test
    void materialDesconhecidoDaErro() {
        assertThatThrownBy(() -> taxas.taxa("cimento", "vendaval")).isInstanceOf(IllegalArgumentException.class);
    }
}

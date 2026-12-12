package br.com.hackapel.previsao;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class MontadorEntradasTest {

    private final MontadorEntradas montador = new MontadorEntradas();

    @Test
    void temUmNomeParaCadaEntrada() {
        // 2 numéricas + 6 tipos (7 menos a referência) + 4 regiões (5 menos a referência)
        assertThat(montador.nomes()).hasSize(12);
        assertThat(montador.nomes()).startsWith("log(1+desalojados)", "log(1+desabrigados)");
        assertThat(montador.nomes()).doesNotContain("tipo=enxurrada", "regiao=Sul");
    }

    @Test
    void referenciaTemTodasAsColunasCategoricasZeradas() {
        double[] x = montador.vetor("enxurrada", "Sul", 0, 0);
        assertThat(x).containsOnly(0.0);
    }

    @Test
    void oneHotMarcaSoAColunaCerta() {
        double[] x = montador.vetor("vendaval", "Nordeste", 99, 0);
        assertThat(x[0]).isCloseTo(Math.log(100), within(1e-12)); // log(1 + 99)
        assertThat(x[montador.nomes().indexOf("tipo=vendaval")]).isEqualTo(1.0);
        assertThat(x[montador.nomes().indexOf("regiao=Nordeste")]).isEqualTo(1.0);
        double soma = 0;
        for (int i = 2; i < x.length; i++) {
            soma += x[i];
        }
        assertThat(soma).isEqualTo(2.0); // exatamente um tipo e uma região marcados
    }

    @Test
    void aceitaVariacoesDeEscrita() {
        assertThat(MontadorEntradas.tipoCanonico("Chuva Intensa")).contains("chuva_intensa");
        assertThat(MontadorEntradas.tipoCanonico("INUNDAÇÃO")).contains("inundacao");
        assertThat(MontadorEntradas.regiaoCanonica("centro-oeste")).contains("Centro-oeste");
        assertThat(MontadorEntradas.regiaoCanonica("Atlântida")).isEmpty();
    }

    @Test
    void recusaTipoInvalido() {
        assertThatThrownBy(() -> montador.vetor("terremoto", "Sul", 0, 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("terremoto");
    }
}

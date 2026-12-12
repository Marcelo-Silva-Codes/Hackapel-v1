package br.com.hackapel.dados;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class EstatisticaTest {

    @Test
    void mediaSimples() {
        assertThat(Estatistica.media(new double[]{1, 2, 3, 10})).isEqualTo(4.0);
    }

    @Test
    void medianaComQuantidadeImparEPar() {
        assertThat(Estatistica.mediana(new double[]{5, 1, 3})).isEqualTo(3.0);
        assertThat(Estatistica.mediana(new double[]{4, 1, 3, 2})).isEqualTo(2.5);
    }

    @Test
    void medianaNaoEPuxadaPorValorGigante() {
        // Mostra por que usamos a mediana: um evento enorme muda a média, mas não a mediana.
        double[] casas = {10, 20, 30, 40, 45000};
        assertThat(Estatistica.mediana(casas)).isEqualTo(30.0);
        assertThat(Estatistica.media(casas)).isEqualTo(9020.0);
    }

    @Test
    void quantilComInterpolacao() {
        double[] valores = {0, 10, 20, 30, 40, 50, 60, 70, 80, 90, 100};
        assertThat(Estatistica.quantil(valores, 0.1)).isEqualTo(10.0);
        assertThat(Estatistica.quantil(valores, 0.9)).isEqualTo(90.0);
        assertThat(Estatistica.quantil(new double[]{0, 10}, 0.25)).isCloseTo(2.5, within(1e-9));
    }

    @Test
    void naoAlteraOVetorOriginal() {
        double[] valores = {3, 1, 2};
        Estatistica.mediana(valores);
        assertThat(valores).containsExactly(3, 1, 2);
    }
}

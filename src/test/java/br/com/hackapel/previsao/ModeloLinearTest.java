package br.com.hackapel.previsao;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class ModeloLinearTest {

    @Test
    void recuperaOsPesosQuandoOsDadosSaoExatamenteLineares() {
        // y = 1 + 2·x1 - 3·x2, sem ruído: o OLS precisa achar exatamente esses pesos.
        double[][] x = {{0, 0}, {1, 0}, {0, 1}, {1, 1}, {2, 3}, {5, 1}};
        double[] y = new double[x.length];
        for (int i = 0; i < x.length; i++) {
            y[i] = 1 + 2 * x[i][0] - 3 * x[i][1];
        }

        ModeloLinear modelo = ModeloLinear.treinar(x, y);

        assertThat(modelo.intercepto()).isCloseTo(1, within(1e-9));
        assertThat(modelo.pesosDasEntradas()[0]).isCloseTo(2, within(1e-9));
        assertThat(modelo.pesosDasEntradas()[1]).isCloseTo(-3, within(1e-9));
        assertThat(modelo.prever(new double[]{10, 10})).isCloseTo(1 + 20 - 30, within(1e-9));
    }

    @Test
    void recusaVetorDeTamanhoErrado() {
        ModeloLinear modelo = ModeloLinear.treinar(
                new double[][]{{0, 0}, {1, 0}, {0, 1}, {1, 1}, {2, 3}}, new double[]{1, 2, 3, 4, 6});
        assertThatThrownBy(() -> modelo.prever(new double[]{1}))
                .isInstanceOf(IllegalArgumentException.class);
    }
}

package br.com.hackapel.previsao;

import org.apache.commons.math3.stat.regression.OLSMultipleLinearRegression;

/**
 * Uma regressão linear já treinada: um intercepto mais um peso por entrada.
 *
 *   previsão = intercepto + peso1 * entrada1 + peso2 * entrada2 + ...
 *
 * O treino usa mínimos quadrados ordinários (OLS): escolhe os pesos que deixam a menor
 * soma dos erros ao quadrado entre a previsão e o valor real. Há uma fórmula fechada
 * para isso, sem tentativa e erro, por isso o resultado é sempre o mesmo para os mesmos dados.
 */
public final class ModeloLinear {

    /** pesos[0] é o intercepto; pesos[1..] seguem a ordem das entradas. */
    private final double[] pesos;

    private ModeloLinear(double[] pesos) {
        this.pesos = pesos;
    }

    /**
     * Treina com uma matriz de entradas (uma linha por evento) e o valor a prever de cada linha.
     */
    public static ModeloLinear treinar(double[][] entradas, double[] alvo) {
        OLSMultipleLinearRegression ols = new OLSMultipleLinearRegression();
        // Por padrão a biblioteca já acrescenta o intercepto: não precisamos de uma coluna de 1s.
        ols.newSampleData(alvo, entradas);
        return new ModeloLinear(ols.estimateRegressionParameters());
    }

    /** Aplica a fórmula: intercepto + soma(peso * entrada). */
    public double prever(double[] entrada) {
        if (entrada.length != pesos.length - 1) {
            throw new IllegalArgumentException("Esperava " + (pesos.length - 1) + " entradas, veio " + entrada.length);
        }
        double soma = pesos[0];
        for (int i = 0; i < entrada.length; i++) {
            soma += pesos[i + 1] * entrada[i];
        }
        return soma;
    }

    public double intercepto() {
        return pesos[0];
    }

    /** Pesos das entradas, sem o intercepto (cópia, para ninguém alterar o modelo). */
    public double[] pesosDasEntradas() {
        double[] copia = new double[pesos.length - 1];
        System.arraycopy(pesos, 1, copia, 0, copia.length);
        return copia;
    }
}

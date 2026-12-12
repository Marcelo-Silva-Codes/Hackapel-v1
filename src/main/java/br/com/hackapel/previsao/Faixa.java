package br.com.hackapel.previsao;

/**
 * Previsão de casas com faixa mínima e máxima.
 *
 * Como a faixa é feita:
 *   1. Na validação, cada evento teve um erro em log: residuo = log(1+real) - log(1+previsto).
 *   2. Pegamos o quantil de 10% e o de 90% desses erros. Ex.: q10 = -1,2 e q90 = +1,4 querem dizer
 *      que em 10% dos eventos o real ficou mais de 1,2 abaixo da previsão (em log) e em 10% ficou
 *      mais de 1,4 acima.
 *   3. Somamos esses quantis à previsão em log e voltamos para casas:
 *        mínimo = e^(previsto + q10) - 1     máximo = e^(previsto + q90) - 1
 *      Entre os dois ficam cerca de 80% dos casos já vistos (de 10% a 90%).
 *
 * Por que em log? Em log o erro tem tamanho parecido para eventos pequenos e grandes; em casas,
 * isso vira uma faixa proporcional: larga para eventos grandes, estreita para eventos pequenos.
 * Por isso a faixa não é simétrica: o máximo fica mais longe da previsão que o mínimo.
 *
 * @param previsto casas previstas (arredondado)
 * @param minimo   limite inferior da faixa (nunca negativo)
 * @param maximo   limite superior da faixa
 */
public record Faixa(long previsto, long minimo, long maximo) {

    /** Quantil usado para o mínimo da faixa. */
    public static final double QUANTIL_INFERIOR = 0.10;
    /** Quantil usado para o máximo da faixa. */
    public static final double QUANTIL_SUPERIOR = 0.90;

    /**
     * @param previstoLog previsão do modelo em log(1+casas)
     * @param q10         quantil de 10% dos erros em log
     * @param q90         quantil de 90% dos erros em log
     */
    public static Faixa de(double previstoLog, double q10, double q90) {
        return new Faixa(
                emCasas(previstoLog),
                emCasas(previstoLog + q10),
                emCasas(previstoLog + q90));
    }

    /** Volta da escala log para casas (expm1 = e^x - 1), sem negativos, arredondando. */
    private static long emCasas(double valorLog) {
        return Math.round(Math.max(0, Math.expm1(valorLog)));
    }

    /** true se o valor real ficou dentro de [mínimo, máximo]. */
    public boolean contem(long casasReais) {
        return casasReais >= minimo && casasReais <= maximo;
    }
}

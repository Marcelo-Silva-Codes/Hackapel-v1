package br.com.hackapel.previsao;

/**
 * Quantidade sugerida de um material: casas × taxa por casa, para a previsão e para a faixa.
 * Arredondamos para cima porque não se compra meia telha.
 *
 * @param nome         nome do material (ex.: "telhas")
 * @param taxaPorCasa  quantidade por casa atingida (estimativa configurável)
 * @param previsto     quantidade para as casas previstas
 * @param minimo       quantidade para o mínimo da faixa
 * @param maximo       quantidade para o máximo da faixa
 */
public record Material(String nome, double taxaPorCasa, long previsto, long minimo, long maximo) {

    public static Material de(String nome, double taxaPorCasa, Faixa casas) {
        return new Material(nome, taxaPorCasa,
                quantidade(casas.previsto(), taxaPorCasa),
                quantidade(casas.minimo(), taxaPorCasa),
                quantidade(casas.maximo(), taxaPorCasa));
    }

    private static long quantidade(long casas, double taxa) {
        return (long) Math.ceil(casas * taxa);
    }
}

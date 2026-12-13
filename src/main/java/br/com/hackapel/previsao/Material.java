package br.com.hackapel.previsao;

/**
 * Quantidade sugerida de um material: casas × taxa por casa, para a previsão e para a faixa.
 * Arredondamos para cima porque não se compra meia telha.
 *
 * @param nome         nome do material (ex.: "telhas")
 * @param taxaPorCasa  quantidade por casa atingida (mediana de compras reais)
 * @param origemTaxa   "tipo" = mediana dos eventos do mesmo tipo; "geral" = mediana de todos os tipos
 *                     (usada quando o tipo tem menos de 10 eventos com compras)
 * @param eventosTaxa  quantos eventos com compras entraram nessa mediana
 * @param previsto     quantidade para as casas previstas
 * @param minimo       quantidade para o mínimo da faixa
 * @param maximo       quantidade para o máximo da faixa
 */
public record Material(String nome, double taxaPorCasa, String origemTaxa, int eventosTaxa,
                       long previsto, long minimo, long maximo) {

    public static Material de(TaxasCompras.Taxa taxa, Faixa casas) {
        return new Material(taxa.material(), taxa.valor(), taxa.origem(), taxa.eventos(),
                quantidade(casas.previsto(), taxa.valor()),
                quantidade(casas.minimo(), taxa.valor()),
                quantidade(casas.maximo(), taxa.valor()));
    }

    /** Quantidade para um número de casas: casas × taxa, arredondado para cima. */
    public static long quantidade(long casas, double taxa) {
        return (long) Math.ceil(casas * taxa);
    }
}

package br.com.hackapel.previsao;

/**
 * Como um método de previsão se saiu nos eventos que ficaram fora do treino.
 *
 * @param erroAbsolutoMedio    média de |previsto - real|, em casas. É puxada pelos eventos gigantes.
 * @param erroAbsolutoMediano  mediana de |previsto - real|, em casas: o erro de um evento "típico".
 * @param erroRelativoMediano  mediana de |previsto - real| / real. 0,8 = errou 80% do valor real
 *                             no evento típico. É a métrica principal, porque compara eventos
 *                             pequenos e grandes na mesma escala.
 * @param r2Log                R² na escala log: fração da variação de log(1+casas) que o método
 *                             explica. 1 = perfeito; 0 = igual a chutar a média; negativo = pior.
 */
public record MetricasValidacao(
        double erroAbsolutoMedio,
        double erroAbsolutoMediano,
        double erroRelativoMediano,
        double r2Log) {
}

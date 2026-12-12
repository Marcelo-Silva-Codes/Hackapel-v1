package br.com.hackapel.previsao;

import java.util.List;

/**
 * Resposta do GET /api/previsao/validacao.
 *
 * @param eventos              quantos eventos foram usados
 * @param partes               número de grupos da validação cruzada
 * @param semente              semente do embaralhamento (fixa = resultado reproduzível)
 * @param modelo               métricas do modelo nos eventos fora do treino
 * @param chuteMediana         métricas de "prever sempre a mediana", para comparação
 * @param modeloGanhaDaMediana true se o erro relativo mediano do modelo é menor que o do chute
 * @param coberturaFaixa       fração dos eventos de fora cujo valor real caiu dentro da faixa
 *                             [mínimo, máximo] prevista para ele (esperado: perto de 0,80)
 * @param quantil10Log         quantil de 10% dos erros em log, usado no mínimo da faixa
 * @param quantil90Log         quantil de 90% dos erros em log, usado no máximo da faixa
 * @param pesos                pesos do modelo final (treinado com todos os eventos)
 */
public record RespostaValidacao(
        int eventos,
        int partes,
        long semente,
        MetricasValidacao modelo,
        MetricasValidacao chuteMediana,
        boolean modeloGanhaDaMediana,
        double coberturaFaixa,
        double quantil10Log,
        double quantil90Log,
        List<Peso> pesos) {
}

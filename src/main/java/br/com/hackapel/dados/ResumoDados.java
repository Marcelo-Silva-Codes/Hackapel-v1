package br.com.hackapel.dados;

import java.util.Map;

/**
 * Resposta do GET /api/dados/resumo: uma visão geral da base usada no treino.
 *
 * @param totalEventos quantidade de eventos no CSV
 * @param porTipo      quantos eventos de cada tipo (do mais comum para o menos comum)
 * @param porRegiao    quantos eventos em cada região
 * @param medianaCasas casas atingidas no evento "típico"
 * @param mediaCasas   média de casas; bem maior que a mediana por causa dos eventos gigantes
 * @param maximoCasas  maior evento da base
 */
public record ResumoDados(
        int totalEventos,
        Map<String, Long> porTipo,
        Map<String, Long> porRegiao,
        double medianaCasas,
        double mediaCasas,
        int maximoCasas) {
}

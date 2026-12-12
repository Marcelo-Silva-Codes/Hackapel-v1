package br.com.hackapel.ia;

import br.com.hackapel.previsao.RespostaPrevisao;

import java.util.List;

/**
 * Resposta do POST /api/previsao/explicacao.
 *
 * @param previsao            a previsão completa (sempre presente, mesmo se a IA falhar)
 * @param explicacao          texto da IA; null se a IA falhou
 * @param modeloUsado         qual modelo respondeu (principal ou reserva); null se falhou
 * @param numerosForaDoPrompt conferência automática: números do texto que não estavam nos dados
 *                            enviados (o esperado é lista vazia)
 * @param erroExplicacao      motivo da falha da IA; null se deu certo
 */
public record RespostaExplicacao(
        RespostaPrevisao previsao,
        String explicacao,
        String modeloUsado,
        List<String> numerosForaDoPrompt,
        String erroExplicacao) {
}

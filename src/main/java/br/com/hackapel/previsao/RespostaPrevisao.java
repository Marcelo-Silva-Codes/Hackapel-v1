package br.com.hackapel.previsao;

import java.util.List;

/**
 * Resposta do POST /api/previsao.
 *
 * @param tipo               tipo do evento (forma padronizada)
 * @param regiao             região (forma padronizada)
 * @param desalojados        como informado
 * @param desabrigados       como informado
 * @param casas              casas previstas, com mínimo e máximo
 * @param coberturaFaixa     na validação, em quantos % dos eventos o real caiu dentro da faixa
 * @param comoLerFaixa       explicação da faixa em português
 * @param materiais          quantidade de cada material (casas × taxa), com faixa
 * @param avisoTaxas         lembrete de que as taxas por casa são estimativas
 * @param eventosParecidos   os eventos passados mais parecidos (primeiro os do mesmo tipo)
 */
public record RespostaPrevisao(
        String tipo,
        String regiao,
        int desalojados,
        int desabrigados,
        Faixa casas,
        double coberturaFaixa,
        String comoLerFaixa,
        List<Material> materiais,
        String avisoTaxas,
        List<EventoParecido> eventosParecidos) {
}

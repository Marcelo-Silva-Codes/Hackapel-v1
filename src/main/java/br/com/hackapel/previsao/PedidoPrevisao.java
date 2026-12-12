package br.com.hackapel.previsao;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/**
 * O que o gestor da Defesa Civil informa sobre o novo evento (corpo do POST /api/previsao).
 *
 * As anotações são regras de validação: o Spring confere antes de chamar o código e,
 * se algo estiver errado, devolve 400 com a mensagem escrita aqui.
 * Os números são Integer (e não int) para conseguirmos detectar quando o campo não veio
 * (null), em vez de virar 0 sem ninguém perceber.
 */
public record PedidoPrevisao(
        @NotBlank(message = "informe o tipo do evento")
        String tipo,

        @NotBlank(message = "informe a região")
        String regiao,

        @NotNull(message = "informe o número de desalojados (0 se não houver)")
        @PositiveOrZero(message = "desalojados não pode ser negativo")
        Integer desalojados,

        @NotNull(message = "informe o número de desabrigados (0 se não houver)")
        @PositiveOrZero(message = "desabrigados não pode ser negativo")
        Integer desabrigados) {
}

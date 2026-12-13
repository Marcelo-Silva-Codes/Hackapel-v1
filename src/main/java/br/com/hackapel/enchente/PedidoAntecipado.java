package br.com.hackapel.enchente;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

/**
 * O que o gestor informa (corpo do POST /api/previsao/antecipada).
 *
 * @param tipo       hoje só "enchente" (ou "inundacao")
 * @param data       data prevista do evento
 * @param avisoInmet nível previsto: verde, amarelo, laranja, vermelho ou roxo
 */
public record PedidoAntecipado(
        @NotBlank(message = "informe o tipo (hoje só \"enchente\")")
        String tipo,

        @NotNull(message = "informe a data prevista do evento (AAAA-MM-DD)")
        LocalDate data,

        @NotBlank(message = "informe o nível do aviso: verde, amarelo, laranja, vermelho ou roxo")
        String avisoInmet) {
}

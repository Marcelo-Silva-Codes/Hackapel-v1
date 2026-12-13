package br.com.hackapel.enchente;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import java.time.LocalDate;

/**
 * O que o gestor informa (corpo do POST /api/previsao/antecipada).
 *
 * @param tipo             hoje só "enchente" (ou "inundacao")
 * @param data             data prevista do evento
 * @param avisoInmet       nível previsto: verde, amarelo, laranja, vermelho ou roxo (é o que define o nível)
 * @param nivelSaoGoncaloM nível previsto do Canal São Gonçalo, em metros (opcional). Se a régua indicar um
 *                         nível mais grave que o aviso, o nivelMaisProvavel sobe (enchente.regua-sao-goncalo)
 * @param nivelLagoaM      nível previsto da Lagoa dos Patos, em metros (opcional; registrado e devolvido,
 *                         ainda não entra na conta: falta corte oficial)
 * @param chuvaPrevistaMm  chuva prevista, em mm (opcional; idem)
 */
public record PedidoAntecipado(
        @NotBlank(message = "informe o tipo (hoje só \"enchente\")")
        String tipo,

        @NotNull(message = "informe a data prevista do evento (AAAA-MM-DD)")
        LocalDate data,

        @NotBlank(message = "informe o nível do aviso: verde, amarelo, laranja, vermelho ou roxo")
        String avisoInmet,

        Double nivelSaoGoncaloM,

        Double nivelLagoaM,

        @PositiveOrZero(message = "a chuva prevista não pode ser negativa")
        Double chuvaPrevistaMm) {
}

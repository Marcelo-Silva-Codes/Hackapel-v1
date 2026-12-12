package br.com.hackapel.ia;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Configuração do cliente de IA, lida do application.properties (que por sua vez lê o .env).
 *
 * @param baseUrl          endereço da API compatível com a OpenAI (Groq)
 * @param apiKey           chave secreta; vem do .env e nunca é escrita em log
 * @param modelo           modelo principal
 * @param modeloReserva    modelo usado quando o principal falha (429, 5xx ou tempo esgotado)
 * @param timeoutConexao   tempo máximo para conectar ao servidor
 * @param timeoutLeitura   tempo máximo esperando a resposta
 * @param esforcoRaciocinio "low", "medium" ou "high" para modelos que raciocinam (gpt-oss no Groq);
 *                          vazio = não envia o parâmetro (para provedores que não o aceitam)
 */
@ConfigurationProperties(prefix = "llm")
public record LlmPropriedades(
        String baseUrl,
        String apiKey,
        String modelo,
        String modeloReserva,
        Duration timeoutConexao,
        Duration timeoutLeitura,
        String esforcoRaciocinio) {

    /** true se a chave foi preenchida no .env. */
    public boolean temChave() {
        return apiKey != null && !apiKey.isBlank();
    }
}

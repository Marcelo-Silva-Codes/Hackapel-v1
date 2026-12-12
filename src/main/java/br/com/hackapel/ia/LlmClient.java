package br.com.hackapel.ia;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Cliente de IA generativa no formato da API da OpenAI (POST /chat/completions).
 * O Groq aceita esse mesmo formato, então trocar de provedor é só mudar o .env.
 *
 * Troca para o modelo reserva quando a falha é do lado do servidor ou passageira:
 *   - 429: limite de uso do modelo principal atingido (comum no plano gratuito);
 *   - 5xx: erro interno do servidor;
 *   - tempo esgotado ou falha de rede (inclusive conexão encerrada no meio da resposta,
 *     que já aconteceu nos testes reais com o Groq por volta dos 15 s);
 *   - resposta vazia.
 * Outros erros 4xx (ex.: 401, chave inválida) NÃO trocam: o reserva falharia do mesmo jeito.
 */
@Component
public class LlmClient {

    private static final Logger log = LoggerFactory.getLogger(LlmClient.class);

    /** Temperatura baixa = respostas mais previsíveis e presas ao texto do prompt. */
    private static final double TEMPERATURA = 0.2;

    /** Conversor de JSON (Jackson) para ler a resposta. */
    private static final ObjectMapper JSON = new ObjectMapper();

    private final LlmPropriedades config;
    private final RestClient http;

    /** Construtor usado pelo Spring: monta o cliente HTTP com os timeouts configurados. */
    @Autowired
    public LlmClient(LlmPropriedades config) {
        this(config, RestClient.builder().requestFactory(fabricaComTimeouts(config)));
    }

    /**
     * Construtor que recebe um builder pronto. Os testes usam este para ligar um servidor
     * simulado (MockRestServiceServer) no lugar do Groq.
     */
    LlmClient(LlmPropriedades config, RestClient.Builder builder) {
        this.config = config;
        this.http = builder
                .baseUrl(config.baseUrl())
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + (config.apiKey() == null ? "" : config.apiKey()))
                .build();
    }

    private static SimpleClientHttpRequestFactory fabricaComTimeouts(LlmPropriedades config) {
        SimpleClientHttpRequestFactory fabrica = new SimpleClientHttpRequestFactory();
        fabrica.setConnectTimeout(config.timeoutConexao());
        fabrica.setReadTimeout(config.timeoutLeitura());
        return fabrica;
    }

    /** Texto devolvido pela IA e qual modelo respondeu. */
    public record RespostaLlm(String texto, String modeloUsado) {
    }

    /**
     * Envia uma conversa (instrução do sistema + pergunta) e devolve o texto da resposta.
     *
     * @throws LlmException se não houver chave ou se os dois modelos falharem
     */
    public RespostaLlm conversar(String instrucaoSistema, String mensagemUsuario) {
        if (!config.temChave()) {
            throw new LlmException("LLM_API_KEY não configurada no .env.");
        }
        try {
            return chamar(config.modelo(), instrucaoSistema, mensagemUsuario);
        } catch (HttpClientErrorException e) {
            // 4xx: erro no PEDIDO (chave inválida, corpo errado...). O reserva falharia igual,
            // exceto no 429, que é limite de uso do modelo principal.
            if (e.getStatusCode().value() != 429) {
                throw new LlmException("A IA recusou o pedido (" + e.getStatusCode() + "): " + e.getMessage(), e);
            }
            return tentarReserva(e, instrucaoSistema, mensagemUsuario);
        } catch (RestClientException | LlmException e) {
            // 5xx, tempo esgotado, conexão encerrada no meio da resposta ou resposta vazia:
            // falhas do lado do servidor ou da rede, que o modelo reserva pode não ter.
            return tentarReserva(e, instrucaoSistema, mensagemUsuario);
        }
    }

    private RespostaLlm tentarReserva(Exception falha, String instrucaoSistema, String mensagemUsuario) {
        // A causa mais interna (ex.: "Connection reset") explica mais que a mensagem genérica do Spring.
        log.warn("Modelo principal {} falhou ({}); tentando o reserva {}.",
                config.modelo(), descrever(falha), config.modeloReserva());
        try {
            return chamar(config.modeloReserva(), instrucaoSistema, mensagemUsuario);
        } catch (RestClientException | LlmException e2) {
            log.warn("Modelo reserva {} também falhou ({}).", config.modeloReserva(), descrever(e2));
            throw new LlmException("Modelo principal e reserva falharam. Último erro: " + descrever(e2), e2);
        }
    }

    private static String descrever(Exception e) {
        Throwable causa = NestedExceptionUtils.getMostSpecificCause(e);
        return causa == e ? e.getMessage() : e.getClass().getSimpleName() + " causado por " + causa;
    }

    private RespostaLlm chamar(String modelo, String instrucaoSistema, String mensagemUsuario) {
        // Corpo no formato da OpenAI: modelo, lista de mensagens com papel e conteúdo, temperatura.
        Map<String, Object> corpo = new LinkedHashMap<>();
        corpo.put("model", modelo);
        corpo.put("temperature", TEMPERATURA);
        corpo.put("messages", List.of(
                Map.of("role", "system", "content", instrucaoSistema),
                Map.of("role", "user", "content", mensagemUsuario)));
        // Os modelos gpt-oss "pensam" antes de responder. Para explicar um texto pronto não é preciso
        // raciocínio longo: "low" responde mais rápido e não gasta os tokens antes da resposta final.
        if (config.esforcoRaciocinio() != null && !config.esforcoRaciocinio().isBlank()) {
            corpo.put("reasoning_effort", config.esforcoRaciocinio());
        }

        // Lemos a resposta como BYTES e convertemos o JSON nós mesmos. Assim funciona mesmo que o
        // servidor não declare "Content-Type: application/json" (já aconteceu: veio octet-stream).
        // Bytes, e não String: sem o cabeçalho, o Spring leria o texto como ISO-8859-1 e os acentos
        // estragariam ("ExplicaÃ§Ã£o"). O Jackson detecta o UTF-8 direto dos bytes, como manda o padrão JSON.
        ResponseEntity<byte[]> resposta = http.post()
                .uri("/chat/completions")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .body(corpo)
                .retrieve()          // 4xx e 5xx viram exceções (HttpClientErrorException / HttpServerErrorException)
                .toEntity(byte[].class);
        byte[] bytes = resposta.getBody() == null ? new byte[0] : resposta.getBody();
        log.debug("Resposta do modelo {}: status {}, Content-Type {}, {} bytes", modelo,
                resposta.getStatusCode(), resposta.getHeaders().getContentType(), bytes.length);

        JsonNode json;
        try {
            json = JSON.readTree(bytes);
        } catch (IOException e) {
            String inicio = new String(bytes, 0, Math.min(200, bytes.length), StandardCharsets.UTF_8);
            throw new LlmException("A IA (" + modelo + ") devolveu algo que não é JSON: " + inicio, e);
        }

        // O texto fica em choices[0].message.content.
        JsonNode escolha = json == null ? JSON.missingNode() : json.path("choices").path(0);
        String texto = escolha.path("message").path("content").asText("");
        if (texto.isBlank()) {
            // finish_reason diz por que o modelo parou: "length" = acabaram os tokens (ex.: no raciocínio).
            throw new LlmException("A IA (" + modelo + ") devolveu uma resposta vazia (finish_reason: "
                    + escolha.path("finish_reason").asText("desconhecido") + ").");
        }
        return new RespostaLlm(texto.strip(), modelo);
    }
}

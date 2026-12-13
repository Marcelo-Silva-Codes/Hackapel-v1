package com.hackapel.api.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class IaAlertaService {

    private static final Pattern TEXT_FIELD_PATTERN =
            Pattern.compile("\"text\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"");

    private final RestClient restClient;
    private final String apiKey;
    private final String model;
    private final Map<String, String> cache = new ConcurrentHashMap<>();

    public IaAlertaService(
            @Value("${gemini.api-key:}") String apiKey,
            @Value("${gemini.model:gemini-2.5-flash-lite}") String model
    ) {
        this.apiKey = apiKey != null ? apiKey.trim() : "";
        this.model = model != null ? model.trim() : "gemini-2.5-flash-lite";
        this.restClient = RestClient.builder()
                .baseUrl("https://generativelanguage.googleapis.com/v1beta")
                .build();

        System.out.println("[IaAlertaService] Modelo=" + this.model + " | API Key carregada=" + !this.apiKey.isBlank());
    }

    public String gerarMensagemAlerta(String material, int atual, int minimo, int sugerido) {
        String fallback = String.format(
                "Alerta de reposicao para %s: saldo atual %d (minimo %d). Sugestao inicial de compra: %d unidades.",
                material, atual, minimo, sugerido
        );

        String chaveCache = material + "|" + atual + "|" + minimo + "|" + sugerido;
        if (cache.containsKey(chaveCache)) {
            return cache.get(chaveCache);
        }

        if (apiKey.isBlank()) {
            System.err.println("[IaAlertaService] GEMINI_API_KEY vazia! Usando fallback.");
            return fallback;
        }

        try {
            String prompt = """
                    Escreva um aviso curto (maximo 2 frases, em portugues claro para gestao publica)
                    sobre reposicao do material %s. Saldo atual: %d, estoque minimo: %d, sugestao de compra: %d.
                    Nao invente numeros alem destes.
                    """.formatted(material, atual, minimo, sugerido);

            Map<String, Object> body = Map.of(
                    "contents", List.of(
                            Map.of("parts", List.of(Map.of("text", prompt)))
                    ),
                    "generationConfig", Map.of("temperature", 0.2)
            );

            String rawJson = restClient.post()
                    .uri("/models/{model}:generateContent?key={key}", model, apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);

            String texto = extrairTexto(rawJson);
            if (texto == null || texto.isBlank()) {
                System.err.println("[IaAlertaService] Resposta sem campo text: " + rawJson);
                return fallback;
            }

            String finalMsg = texto.trim();
            cache.put(chaveCache, finalMsg);
            return finalMsg;
        } catch (Exception e) {
            System.err.println("[IaAlertaService] Erro ao chamar Gemini (" + model + "): " + e.getMessage());
            return fallback;
        }
    }

    private String extrairTexto(String rawJson) {
        if (rawJson == null || rawJson.isBlank()) {
            return null;
        }
        Matcher matcher = TEXT_FIELD_PATTERN.matcher(rawJson);
        if (!matcher.find()) {
            return null;
        }
        String escapado = matcher.group(1);
        return escapado
                .replace("\\n", "\n")
                .replace("\\r", "")
                .replace("\\t", " ")
                .replace("\\\"", "\"")
                .replace("\\\\", "\\");
    }
}
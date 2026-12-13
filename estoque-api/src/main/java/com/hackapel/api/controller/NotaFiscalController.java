package com.hackapel.api.controller;

import com.hackapel.api.exception.RecursoNaoEncontradoException;
import com.hackapel.api.model.EventoClimatico;
import com.hackapel.api.model.MaterialEstoque;
import com.hackapel.api.service.GestaoEstoqueService;
import com.hackapel.api.service.ConversorUnidades;
import com.hackapel.api.service.LeitorNotaFiscalService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClient;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@RestController
@RequestMapping("/api/notas-fiscais")
@CrossOrigin(origins = "*")
public class NotaFiscalController {

    private static final Pattern GEMINI_TEXT_PATTERN =
            Pattern.compile("\"text\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"");

    private static final Pattern OBJECT_BLOCK_PATTERN =
            Pattern.compile("\\{[^{}]*\\}");

    private static final Pattern STRING_FIELD_PATTERN =
            Pattern.compile("\"%s\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"");

    private static final Pattern NUMBER_FIELD_PATTERN =
            Pattern.compile("\"%s\"\\s*:\\s*(-?\\d+)");

    private final GestaoEstoqueService gestaoEstoqueService;
    private final LeitorNotaFiscalService leitorNota;
    private final RestClient restClient;
    private final String apiKey;
    private final String model;

    public NotaFiscalController(
            GestaoEstoqueService gestaoEstoqueService,
            LeitorNotaFiscalService leitorNota,
            @Value("${gemini.api-key:}") String apiKey,
            @Value("${gemini.model:gemini-2.5-flash-lite}") String model
    ) {
        this.gestaoEstoqueService = gestaoEstoqueService;
        this.leitorNota = leitorNota;
        this.apiKey = apiKey != null ? apiKey.trim() : "";
        this.model = model != null ? model.trim() : "gemini-2.5-flash-lite";
        this.restClient = RestClient.builder()
                .baseUrl("https://generativelanguage.googleapis.com/v1beta")
                .build();
    }

    public record ItemExtraidoNota(
            String nome,
            String unidade,
            Integer quantidade,
            Integer estoqueMinimoSugerido
    ) {}

    public record PreviaNotaResponse(
            String nomeArquivo,
            boolean extraidoPorIa,
            String observacao,
            List<ItemExtraidoNota> itens
    ) {}

    public record ConfirmarNotaRequest(
            List<ItemExtraidoNota> itensConfirmados
    ) {}

    /**
     * Prévia da nota: XML da NF-e (direto), PDF ou foto (Groq), via LeitorNotaFiscalService.
     * Não grava nada; o gestor confere e confirma em /confirmar.
     * estoqueMinimoSugerido = 0: a nota não diz o mínimo, e 0 evita que a confirmação troque o
     * mínimo já cadastrado (darEntradaPorNota só troca o mínimo quando ele vem maior que 0).
     */
    @PostMapping(value = "/extrair", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public PreviaNotaResponse extrairNota(@RequestParam("arquivo") MultipartFile arquivo) throws java.io.IOException {
        String nomeArquivo = arquivo.getOriginalFilename() != null ? arquivo.getOriginalFilename() : "nota";
        LeitorNotaFiscalService.Leitura leitura =
                leitorNota.ler(nomeArquivo, arquivo.getContentType(), arquivo.getBytes());

        // Unidade do estoque manda: se o material já existe com outra unidade, converte quando dá
        // (volume -> litros) ou avisa o gestor na observação para ele conferir antes de confirmar.
        List<String> notas = new ArrayList<>();
        List<ItemExtraidoNota> itens = new ArrayList<>();
        for (LeitorNotaFiscalService.ItemLido i : leitura.itens()) {
            MaterialEstoque noEstoque = gestaoEstoqueService.buscarPorNomeEquivalente(i.nome()).orElse(null);
            if (noEstoque == null) {
                itens.add(new ItemExtraidoNota(i.nome(), i.unidade(), i.quantidade(), 0));
                continue;
            }
            if (ConversorUnidades.mesmaUnidade(noEstoque.getUnidade(), i.unidade())) {
                // Mesma unidade com outra sigla (PCT = PAC): usa a sigla do estoque.
                itens.add(new ItemExtraidoNota(noEstoque.getNome(), noEstoque.getUnidade(), i.quantidade(), 0));
                continue;
            }
            String unidadeEstoque = noEstoque.getUnidade();
            java.util.Optional<java.math.BigDecimal> litros = ConversorUnidades.ehLitro(unidadeEstoque)
                    ? ConversorUnidades.litrosPorUnidade(i.descricao()) : java.util.Optional.empty();
            if (litros.isPresent()) {
                int convertida = java.math.BigDecimal.valueOf(i.quantidade()).multiply(litros.get())
                        .setScale(0, java.math.RoundingMode.CEILING).intValueExact();
                itens.add(new ItemExtraidoNota(noEstoque.getNome(), unidadeEstoque, convertida, 0));
                notas.add(i.nome() + ": " + i.quantidade() + " " + i.unidade() + " × "
                        + litros.get().stripTrailingZeros().toPlainString() + " L = " + convertida + " " + unidadeEstoque + ".");
            } else {
                itens.add(new ItemExtraidoNota(noEstoque.getNome(), i.unidade(), i.quantidade(), 0));
                notas.add("ATENÇÃO " + i.nome() + ": a nota está em " + i.unidade() + " e o estoque em "
                        + unidadeEstoque + ". Converta a quantidade para " + unidadeEstoque + " antes de confirmar.");
            }
        }
        String observacao = notas.isEmpty() ? leitura.observacao()
                : leitura.observacao() + " Unidades: " + String.join(" ", notas);
        return new PreviaNotaResponse(nomeArquivo, leitura.automatico(), observacao, itens);
    }

    /** Leitura antiga com o Gemini (texto do arquivo). Mantida para referência; não está mais ligada a rota. */
    PreviaNotaResponse extrairNotaComGemini(MultipartFile arquivo) {
        String nomeArquivo = arquivo.getOriginalFilename() != null ? arquivo.getOriginalFilename() : "nota";

        if (apiKey.isBlank()) {
            return new PreviaNotaResponse(
                    nomeArquivo,
                    false,
                    "GEMINI_API_KEY nao configurada. Preencha os itens manualmente antes de confirmar.",
                    Collections.emptyList()
            );
        }

        try {
            String conteudoTexto = new String(arquivo.getBytes(), StandardCharsets.UTF_8);
            if (conteudoTexto.isBlank()) {
                return new PreviaNotaResponse(
                        nomeArquivo,
                        false,
                        "Arquivo vazio ou sem texto legivel.",
                        Collections.emptyList()
                );
            }

            String prompt = """
                    Extraia os itens de material/insumo desta nota fiscal e responda APENAS um array JSON valido,
                    sem markdown (nada de ```) e sem texto extra, neste formato exato:
                    [{"nome":"LONA","unidade":"UNIDADE","quantidade":40,"estoqueMinimoSugerido":20}]
                    Se nao encontrar itens claros, responda [].

                    Conteudo da nota:
                    """ + conteudoTexto;

            Map<String, Object> body = Map.of(
                    "contents", List.of(Map.of("parts", List.of(Map.of("text", prompt)))),
                    "generationConfig", Map.of("temperature", 0.1)
            );

            String rawGeminiJson = restClient.post()
                    .uri("/models/{model}:generateContent?key={key}", model, apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);

            String textoResposta = extrairCampoTextoGemini(rawGeminiJson);
            if (textoResposta == null || textoResposta.isBlank()) {
                return new PreviaNotaResponse(
                        nomeArquivo,
                        false,
                        "IA nao retornou texto estruturado. Revise manualmente antes de confirmar.",
                        Collections.emptyList()
                );
            }

            List<ItemExtraidoNota> itens = parsearItensJson(textoResposta);
            if (itens.isEmpty()) {
                return new PreviaNotaResponse(
                        nomeArquivo,
                        false,
                        "Nenhum item valido identificado na resposta da IA. Revise manualmente antes de confirmar.",
                        Collections.emptyList()
                );
            }

            return new PreviaNotaResponse(
                    nomeArquivo,
                    true,
                    "Previa extraida pela IA. Confira nomes, unidades e quantidades antes de confirmar a entrada no estoque.",
                    itens
            );
        } catch (Exception e) {
            Throwable raiz = e.getCause() != null ? e.getCause() : e;
            System.err.println("[NotaFiscalController] Falha I/O: " + raiz.getClass().getName() + " - " + raiz.getMessage());
            return new PreviaNotaResponse(
                    nomeArquivo,
                    false,
                    "Falha ao processar a nota automaticamente: " + raiz.getMessage(),
                    Collections.emptyList()
            );
        }
    }

    @PostMapping("/confirmar")
    public List<MaterialEstoque> confirmarNota(@RequestBody ConfirmarNotaRequest request) {
        if (request == null || request.itensConfirmados() == null || request.itensConfirmados().isEmpty()) {
            throw new IllegalArgumentException("Envie ao menos um item confirmado para dar entrada no estoque.");
        }

        List<MaterialEstoque> atualizados = new ArrayList<>();
        for (ItemExtraidoNota item : request.itensConfirmados()) {
            if (item.nome() == null || item.nome().isBlank()) {
                continue;
            }
            int qtd = item.quantidade() != null ? item.quantidade() : 0;
            int min = item.estoqueMinimoSugerido() != null ? item.estoqueMinimoSugerido() : 10;
            MaterialEstoque salvo = gestaoEstoqueService.darEntradaPorNota(
                    item.nome(),
                    item.unidade(),
                    qtd,
                    min
            );
            atualizados.add(salvo);
        }
        return atualizados;
    }

    private String extrairCampoTextoGemini(String rawJson) {
        if (rawJson == null || rawJson.isBlank()) {
            return null;
        }
        Matcher matcher = GEMINI_TEXT_PATTERN.matcher(rawJson);
        if (!matcher.find()) {
            return null;
        }
        return desescaparJsonString(matcher.group(1));
    }

    private List<ItemExtraidoNota> parsearItensJson(String texto) {
        String limpo = texto.trim();
        if (limpo.startsWith("```")) {
            limpo = limpo.replaceFirst("^```[a-zA-Z]*\\s*", "");
            limpo = limpo.replaceFirst("\\s*```$", "");
        }

        Matcher objMatcher = OBJECT_BLOCK_PATTERN.matcher(limpo);
        List<ItemExtraidoNota> itens = new ArrayList<>();

        while (objMatcher.find()) {
            String bloco = objMatcher.group();
            String nome = extrairString(bloco, "nome");
            if (nome == null || nome.isBlank()) {
                continue;
            }
            String unidade = extrairString(bloco, "unidade");
            Integer quantidade = extrairInteiro(bloco, "quantidade");
            Integer minimo = extrairInteiro(bloco, "estoqueMinimoSugerido");

            itens.add(new ItemExtraidoNota(
                    nome.trim().toUpperCase(),
                    (unidade != null && !unidade.isBlank()) ? unidade.trim().toUpperCase() : "UNIDADE",
                    quantidade != null ? Math.max(0, quantidade) : 0,
                    minimo != null ? Math.max(0, minimo) : 10
            ));
        }

        return itens;
    }

    private String extrairString(String bloco, String campo) {
        Pattern p = Pattern.compile(String.format(STRING_FIELD_PATTERN.pattern(), Pattern.quote(campo)));
        Matcher m = p.matcher(bloco);
        if (!m.find()) {
            return null;
        }
        return desescaparJsonString(m.group(1));
    }

    private Integer extrairInteiro(String bloco, String campo) {
        Pattern p = Pattern.compile(String.format(NUMBER_FIELD_PATTERN.pattern(), Pattern.quote(campo)));
        Matcher m = p.matcher(bloco);
        if (!m.find()) {
            return null;
        }
        try {
            return Integer.parseInt(m.group(1));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String desescaparJsonString(String raw) {
        return raw
                .replace("\\n", "\n")
                .replace("\\r", "")
                .replace("\\t", " ")
                .replace("\\\"", "\"")
                .replace("\\\\", "\\");
    }
}
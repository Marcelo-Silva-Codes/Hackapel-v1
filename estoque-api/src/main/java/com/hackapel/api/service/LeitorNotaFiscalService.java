package com.hackapel.api.service;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import tools.jackson.databind.json.JsonMapper;

import javax.imageio.ImageIO;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Lê os itens de uma nota fiscal para a PRÉVIA da entrada no estoque. Nada é gravado aqui: o gestor
 * confere e corrige na tela, e só o "confirmar" soma ao estoque.
 *
 * Cada formato pelo caminho mais confiável:
 *   - XML da NF-e: leitura direta das tags (xProd, qCom, uCom). Exata, sem IA.
 *   - PDF (DANFE) com texto: o PDFBox tira o texto e o Groq organiza os itens em JSON.
 *   - PDF escaneado (sem texto) ou foto: a imagem vai para o modelo do Groq que lê imagens.
 * Em todos, o nome do item é ligado ao código do material da previsão (MapeadorMateriais), para o
 * estoque casar com o plano.
 *
 * A IA só LÊ o que está na nota (o pedido proíbe calcular ou inventar). Se a IA falhar ou não houver
 * chave, a prévia volta vazia com o motivo, e o gestor preenche à mão.
 */
@Service
public class LeitorNotaFiscalService {

    /** O Groq aceita imagem em base64 de até 4 MB; reduzimos fotos grandes para ficar bem abaixo. */
    private static final int LADO_MAXIMO_IMAGEM = 1600;

    /**
     * Item lido da nota (quantidade e unidade como estão na nota).
     * @param descricao texto original do item na nota (ex.: "AGUA MINERAL 5L"): serve para converter
     *                  a unidade depois, já que o nome vira o código (AGUA_MINERAL)
     */
    public record ItemLido(String nome, String unidade, int quantidade, String descricao) {
    }

    /**
     * @param automatico true = itens lidos sem digitação (XML ou IA); false = o gestor preenche
     * @param observacao como foi lido, ou por que não foi
     */
    public record Leitura(boolean automatico, String observacao, List<ItemLido> itens) {
    }

    private final RestClient groq;
    private final String apiKey;
    private final String modeloTexto;
    private final String modeloImagem;
    private final JsonMapper json = JsonMapper.builder().build();

    public LeitorNotaFiscalService(@Value("${groq.base-url}") String baseUrl,
                                   @Value("${groq.api-key:}") String apiKey,
                                   @Value("${groq.modelo-texto}") String modeloTexto,
                                   @Value("${groq.modelo-imagem}") String modeloImagem) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.modeloTexto = modeloTexto;
        this.modeloImagem = modeloImagem;
        // Ler imagem pode levar uns segundos; 60 s de leitura evita cortar no meio.
        SimpleClientHttpRequestFactory tempos = new SimpleClientHttpRequestFactory();
        tempos.setConnectTimeout(10_000);
        tempos.setReadTimeout(60_000);
        this.groq = RestClient.builder().baseUrl(baseUrl).requestFactory(tempos).build();
        System.out.println("[LeitorNotaFiscal] Groq: chave carregada=" + !this.apiKey.isBlank()
                + " | texto=" + modeloTexto + " | imagem=" + modeloImagem);
    }

    public Leitura ler(String nomeArquivo, String contentType, byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return falha("Arquivo vazio.");
        }
        try {
            if (ehXml(nomeArquivo, contentType, bytes)) {
                return lerXml(bytes);
            }
            if (ehPdf(bytes)) {
                return lerPdf(bytes);
            }
            if (contentType != null && contentType.startsWith("image/")) {
                return lerImagem(bytes, "Foto da nota lida pela IA (Groq).");
            }
            return falha("Formato não reconhecido. Envie o XML da NF-e, o PDF (DANFE) ou uma foto da nota.");
        } catch (Exception e) {
            System.err.println("[LeitorNotaFiscal] Falha ao ler " + nomeArquivo + ": " + e.getMessage());
            return falha("Não foi possível ler a nota automaticamente (" + e.getMessage()
                    + "). Preencha os itens manualmente antes de confirmar.");
        }
    }

    // ---- XML da NF-e: sem IA ------------------------------------------------------------------

    private static boolean ehXml(String nome, String contentType, byte[] bytes) {
        if (nome != null && nome.toLowerCase(Locale.ROOT).endsWith(".xml")) return true;
        if (contentType != null && contentType.contains("xml")) return true;
        String inicio = new String(bytes, 0, Math.min(bytes.length, 64), StandardCharsets.UTF_8).stripLeading();
        return inicio.startsWith("<");
    }

    Leitura lerXml(byte[] bytes) throws Exception {
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        // Segurança: XML enviado pelo usuário não pode puxar arquivos ou URLs externas (XXE).
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        f.setXIncludeAware(false);
        f.setExpandEntityReferences(false);
        f.setNamespaceAware(true);
        Document doc = f.newDocumentBuilder().parse(new ByteArrayInputStream(bytes));

        // Na NF-e, cada item é um <det> com <prod>: xProd (descrição), qCom (quantidade), uCom (unidade).
        NodeList dets = doc.getElementsByTagNameNS("*", "det");
        List<ItemLido> itens = new ArrayList<>();
        for (int i = 0; i < dets.getLength(); i++) {
            Element det = (Element) dets.item(i);
            String descricao = texto(det, "xProd");
            if (descricao == null) continue;
            itens.add(new ItemLido(MapeadorMateriais.nomeNoEstoque(descricao),
                    unidade(texto(det, "uCom")), inteiro(texto(det, "qCom")), descricao));
        }
        if (itens.isEmpty()) {
            return falha("O XML não tem itens de NF-e (<det>/<prod>). Confira se é o XML da nota.");
        }
        return new Leitura(true, "Itens lidos do XML da NF-e (leitura direta, sem IA). Confira antes de confirmar.",
                itens);
    }

    private static String texto(Element pai, String tag) {
        NodeList nos = pai.getElementsByTagNameNS("*", tag);
        return nos.getLength() == 0 ? null : nos.item(0).getTextContent().trim();
    }

    // ---- PDF (DANFE) ----------------------------------------------------------------------------

    private static boolean ehPdf(byte[] bytes) {
        return bytes.length > 4 && bytes[0] == '%' && bytes[1] == 'P' && bytes[2] == 'D' && bytes[3] == 'F';
    }

    private Leitura lerPdf(byte[] bytes) throws Exception {
        try (PDDocument pdf = Loader.loadPDF(bytes)) {
            String texto = new PDFTextStripper().getText(pdf);
            if (texto != null && texto.strip().length() > 30) {
                return pedirIa(modeloTexto, texto, null, "PDF lido: texto extraído e itens organizados pela IA (Groq).");
            }
            // Sem texto = PDF escaneado: a primeira página (onde ficam os itens do DANFE) vira imagem.
            BufferedImage pagina = new PDFRenderer(pdf).renderImageWithDPI(0, 150);
            return lerImagem(paraJpeg(pagina), "PDF escaneado: primeira página lida como imagem pela IA (Groq).");
        }
    }

    // ---- Foto -----------------------------------------------------------------------------------

    private Leitura lerImagem(byte[] bytes, String observacao) throws Exception {
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(bytes));
        if (img == null) {
            return falha("Formato de imagem não suportado (use JPG ou PNG).");
        }
        String dataUrl = "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(paraJpeg(reduzir(img)));
        return pedirIa(modeloImagem, null, dataUrl, observacao);
    }

    private static BufferedImage reduzir(BufferedImage img) {
        int maior = Math.max(img.getWidth(), img.getHeight());
        if (maior <= LADO_MAXIMO_IMAGEM) return img;
        double escala = (double) LADO_MAXIMO_IMAGEM / maior;
        int w = (int) (img.getWidth() * escala), h = (int) (img.getHeight() * escala);
        BufferedImage menor = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        menor.getGraphics().drawImage(img.getScaledInstance(w, h, Image.SCALE_SMOOTH), 0, 0, null);
        return menor;
    }

    private static byte[] paraJpeg(BufferedImage img) throws Exception {
        // JPEG não tem transparência: converte para RGB antes (PNG com fundo transparente falharia).
        BufferedImage rgb = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_RGB);
        rgb.getGraphics().drawImage(img, 0, 0, java.awt.Color.WHITE, null);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(rgb, "jpg", out);
        return out.toByteArray();
    }

    // ---- Groq -----------------------------------------------------------------------------------

    private static final String INSTRUCAO = """
            Você lê notas fiscais brasileiras (DANFE ou NF-e) e extrai os itens comprados.
            Responda APENAS um objeto JSON, sem texto antes ou depois, neste formato:
            {"itens":[{"nome":"descrição do item","codigo":"CODIGO ou null","quantidade":10,"unidade":"UN"}]}
            Regras:
            - Use a quantidade e a unidade exatamente como estão na nota (colunas QTD/QUANT e UN/UNID).
              Não calcule, não converta e não invente números.
            - "codigo": se o item for um destes materiais, o código correspondente; senão null:
              %s
            - Ignore impostos, totais, frete e dados do emitente: só os itens (produtos).
            - Se não encontrar itens, responda {"itens":[]}.
            """.formatted(MapeadorMateriais.codigosConhecidos());

    private Leitura pedirIa(String modelo, String texto, String imagemDataUrl, String observacao) {
        if (apiKey.isBlank()) {
            return falha("Chave do Groq (LLM_API_KEY) não configurada: preencha os itens manualmente antes de confirmar.");
        }
        Object conteudo = imagemDataUrl == null
                ? "Texto da nota fiscal:\n\n" + texto
                : List.of(Map.of("type", "text", "text", "Extraia os itens desta nota fiscal."),
                          Map.of("type", "image_url", "image_url", Map.of("url", imagemDataUrl)));
        Map<String, Object> corpo = new LinkedHashMap<>();
        corpo.put("model", modelo);
        corpo.put("messages", List.of(Map.of("role", "system", "content", INSTRUCAO),
                                      Map.of("role", "user", "content", conteudo)));
        corpo.put("temperature", 0.1);
        if (modelo.startsWith("openai/gpt-oss")) {
            corpo.put("reasoning_effort", "low"); // esses modelos "pensam" antes; low evita demora
        } else if (modelo.startsWith("qwen/")) {
            // O Qwen escreve o raciocínio antes da resposta; "hidden" devolve só a resposta (o JSON).
            corpo.put("reasoning_format", "hidden");
        }

        String resposta = groq.post().uri("/chat/completions")
                .header("Authorization", "Bearer " + apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(json.writeValueAsString(corpo))
                .retrieve()
                .body(String.class);

        List<ItemLido> itens = itensDaResposta(resposta);
        if (itens.isEmpty()) {
            return falha("A IA não encontrou itens na nota. Preencha manualmente antes de confirmar.");
        }
        return new Leitura(true, observacao + " Confira nomes e quantidades antes de confirmar.", itens);
    }

    /** Tira os itens do JSON devolvido pela IA (tolerante a texto em volta do JSON). */
    @SuppressWarnings("unchecked")
    List<ItemLido> itensDaResposta(String respostaGroq) {
        Map<String, Object> r = json.readValue(respostaGroq, Map.class);
        List<Map<String, Object>> escolhas = (List<Map<String, Object>>) r.get("choices");
        String conteudo = (String) ((Map<String, Object>) escolhas.get(0).get("message")).get("content");
        int ini = conteudo.indexOf('{'), fim = conteudo.lastIndexOf('}');
        if (ini < 0 || fim <= ini) return List.of();
        Map<String, Object> dados = json.readValue(conteudo.substring(ini, fim + 1), Map.class);
        Object lista = dados.get("itens");
        if (!(lista instanceof List<?> brutos)) return List.of();

        List<ItemLido> itens = new ArrayList<>();
        for (Object o : brutos) {
            if (!(o instanceof Map<?, ?> m)) continue;
            String nome = m.get("nome") == null ? null : m.get("nome").toString();
            String codigo = m.get("codigo") == null ? null : m.get("codigo").toString();
            if (nome == null || nome.isBlank()) continue;
            // Código da IA só vale se for um dos conhecidos; senão, as palavras-chave decidem.
            String noEstoque = MapeadorMateriais.codigoPara(codigo).orElse(MapeadorMateriais.nomeNoEstoque(nome));
            itens.add(new ItemLido(noEstoque, unidade(str(m.get("unidade"))), inteiro(str(m.get("quantidade"))), nome));
        }
        return itens;
    }

    // ---- utilidades -----------------------------------------------------------------------------

    private static String str(Object o) {
        return o == null ? null : o.toString();
    }

    private static String unidade(String u) {
        return u == null || u.isBlank() ? "UN" : u.trim().toUpperCase();
    }

    /** "10.0000" (XML) ou "10,00" (DANFE) -> 10. Quantidade fracionada é arredondada para cima. */
    static int inteiro(String valor) {
        if (valor == null || valor.isBlank()) return 0;
        String v = valor.trim();
        // Formato brasileiro "1.234,56": tira o ponto de milhar e troca a vírgula.
        if (v.contains(",")) v = v.replace(".", "").replace(',', '.');
        try {
            return new BigDecimal(v).setScale(0, RoundingMode.CEILING).max(BigDecimal.ZERO).intValueExact();
        } catch (ArithmeticException | NumberFormatException e) {
            return 0;
        }
    }

    private static Leitura falha(String motivo) {
        return new Leitura(false, motivo, List.of());
    }
}

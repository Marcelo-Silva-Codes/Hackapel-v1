package br.com.hackapel.previsao;

import br.com.hackapel.dados.Estatistica;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Quantidade de cada material por casa atingida, calculada de COMPRAS REAIS.
 *
 * Fonte: dados/gerados/eventos_x_compras.csv (scripts/cruzar_eventos_compras.py), que liga as
 * compras emergenciais das prefeituras do RS (LicitaCon, 2016–2025) aos desastres do Atlas.
 *
 * Como a taxa é calculada:
 *   1. Para cada evento: taxa = unidades compradas ÷ casas atingidas.
 *   2. Só entram eventos com pelo menos 20 casas e 10 unidades do material: com números menores,
 *      uma compra pequena ou uma casa a mais muda muito a divisão (ruído).
 *   3. A taxa de cada tipo é a MEDIANA dessas divisões (não é puxada por compras extremas).
 *   4. Se o tipo tiver menos de 10 eventos, usamos a mediana GERAL (todos os tipos juntos):
 *      poucos eventos não dão uma mediana confiável.
 *
 * Substitui as taxas fixas antigas (40 telhas e 2 lonas por casa), que eram chutes.
 */
@Component
public class TaxasCompras {

    private static final Logger log = LoggerFactory.getLogger(TaxasCompras.class);

    /** Evento só entra na conta se tiver ao menos esta quantidade de casas atingidas. */
    public static final int MIN_CASAS = 20;
    /** ... e ao menos esta quantidade do material comprada. */
    public static final int MIN_UNIDADES = 10;
    /** Tipo com menos eventos que isto usa a taxa geral. */
    public static final int MIN_EVENTOS_TIPO = 10;

    /** Material -> coluna do CSV com a quantidade comprada (ordem alfabética, para a resposta). */
    static final Map<String, String> COLUNAS = new TreeMap<>(Map.of("telhas", "telhas_un", "lonas", "lonas"));

    /** Chave usada para a taxa de todos os tipos juntos. */
    public static final String GERAL = "geral";

    public static final String AVISO = "As taxas por casa são medianas de compras emergenciais reais das "
            + "prefeituras do RS (LicitaCon 2016–2025) ligadas a desastres do Atlas. São poucos eventos por tipo; "
            + "confirmar com a Defesa Civil. A taxa de lonas está subestimada: muitas compras de lona foram em "
            + "metro, m² ou jogo, unidades que não entram na conta.";

    /**
     * Taxa de um material.
     *
     * @param material nome do material ("telhas", "lonas")
     * @param valor    unidades por casa atingida
     * @param origem   "tipo" (mediana do próprio tipo) ou "geral" (mediana de todos os tipos)
     * @param tipo     tipo de evento a que a taxa se refere ("geral" quando é a geral)
     * @param eventos  quantos eventos entraram na mediana usada
     */
    public record Taxa(String material, double valor, String origem, String tipo, int eventos) {
    }

    /** material -> (tipo ou "geral") -> lista das taxas de cada evento */
    private final Map<String, Map<String, List<Double>>> amostras;

    /** Construtor usado pelo Spring (@Autowired: há dois construtores e este é o principal). */
    @Autowired
    public TaxasCompras(@Value("${previsao.arquivo-compras}") String caminho) {
        this(Path.of(caminho));
        tabela().forEach(t -> log.info("Taxa {} / {}: {} por casa ({}, {} eventos)",
                t.material(), t.tipo(), String.format("%.2f", t.valor()), t.origem(), t.eventos()));
    }

    /** Construtor usado pelos testes, com um arquivo qualquer. */
    TaxasCompras(Path arquivo) {
        this.amostras = ler(arquivo);
    }

    /** Materiais disponíveis, em ordem alfabética. */
    public List<String> materiais() {
        return List.copyOf(COLUNAS.keySet());
    }

    /** Taxa usada para um material num tipo de evento (a do tipo, ou a geral se o tipo tiver poucos eventos). */
    public Taxa taxa(String material, String tipo) {
        Map<String, List<Double>> porTipo = amostras.get(material);
        if (porTipo == null) {
            throw new IllegalArgumentException("Material sem taxa: " + material);
        }
        List<Double> doTipo = porTipo.getOrDefault(tipo, List.of());
        if (!GERAL.equals(tipo) && doTipo.size() >= MIN_EVENTOS_TIPO) {
            return new Taxa(material, mediana(doTipo), "tipo", tipo, doTipo.size());
        }
        List<Double> geral = porTipo.getOrDefault(GERAL, List.of());
        if (geral.isEmpty()) {
            throw new IllegalStateException("Nenhum evento com compras de " + material + " suficientes para calcular a taxa.");
        }
        return new Taxa(material, mediana(geral), "geral", GERAL, geral.size());
    }

    /** Tabela completa: para cada material, a geral e a de cada tipo com eventos suficientes. */
    public List<Taxa> tabela() {
        List<Taxa> linhas = new ArrayList<>();
        for (String material : materiais()) {
            linhas.add(taxa(material, GERAL));
            for (String tipo : MontadorEntradas.TIPOS) {
                Taxa t = taxa(material, tipo);
                if (t.origem().equals("tipo")) {
                    linhas.add(t);
                }
            }
        }
        return linhas;
    }

    /** Quantos eventos de cada tipo entraram na conta (inclusive os tipos que usam a geral). */
    public Map<String, Integer> eventosPorTipo(String material) {
        Map<String, Integer> contagem = new LinkedHashMap<>();
        amostras.get(material).forEach((tipo, lista) -> contagem.put(tipo, lista.size()));
        return contagem;
    }

    private static double mediana(List<Double> valores) {
        return Estatistica.mediana(valores.stream().mapToDouble(Double::doubleValue).toArray());
    }

    private static Map<String, Map<String, List<Double>>> ler(Path arquivo) {
        if (!Files.exists(arquivo)) {
            throw new IllegalStateException("Arquivo de compras não encontrado: " + arquivo.toAbsolutePath()
                    + ". Gere-o com: python scripts/cruzar_eventos_compras.py");
        }
        Map<String, Map<String, List<Double>>> resultado = new TreeMap<>();
        COLUNAS.keySet().forEach(m -> resultado.put(m, new TreeMap<>()));

        CSVFormat formato = CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true).setTrim(true).get();
        try (Reader leitor = Files.newBufferedReader(arquivo, StandardCharsets.UTF_8);
             CSVParser parser = CSVParser.parse(leitor, formato)) {
            for (CSVRecord linha : parser) {
                int casas = Integer.parseInt(linha.get("casas"));
                if (casas < MIN_CASAS) {
                    continue;
                }
                String tipo = linha.get("tipo");
                for (Map.Entry<String, String> material : COLUNAS.entrySet()) {
                    double unidades = Double.parseDouble(linha.get(material.getValue()));
                    if (unidades < MIN_UNIDADES) {
                        continue;
                    }
                    double taxa = unidades / casas;
                    Map<String, List<Double>> porTipo = resultado.get(material.getKey());
                    porTipo.computeIfAbsent(tipo, t -> new ArrayList<>()).add(taxa);
                    porTipo.computeIfAbsent(GERAL, t -> new ArrayList<>()).add(taxa);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Erro ao ler " + arquivo, e);
        }
        return resultado;
    }
}

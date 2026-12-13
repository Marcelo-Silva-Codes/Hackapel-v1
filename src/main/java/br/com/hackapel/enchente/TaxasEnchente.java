package br.com.hackapel.enchente;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Taxas por casa dos materiais para as FAMÍLIAS atingidas, lidas de dados/gerados/taxas_enchente.csv
 * (gerado por scripts/calcular_taxas_enchente.py).
 *
 * Cada taxa é a mediana do que as prefeituras do RS compraram por casa atingida em enchentes
 * (ex.: cesta básica = 3,1 por casa, mediana de 27 eventos). Só entram os materiais escolhidos no
 * application.yml e com eventos suficientes (min-eventos), para não usar número de 1 ou 2 casos.
 */
@Component
public class TaxasEnchente {

    /**
     * @param material  código do material (ex.: "cesta_basica")
     * @param categoria categoria (ex.: "alimentacao")
     * @param unidade   unidade em que a taxa foi medida (ex.: "UN")
     * @param porCasa   quantidade por casa atingida (BigDecimal: conta exata, sem erro de arredondamento)
     * @param eventos   quantos eventos reais entraram na mediana
     */
    public record Taxa(String material, String categoria, String unidade, BigDecimal porCasa, int eventos) {
    }

    private final List<Taxa> taxas;

    public TaxasEnchente(EnchentePropriedades config) {
        this.taxas = filtrar(ler(Path.of(config.familias().arquivoTaxas())),
                config.familias().materiais(), config.familias().minEventos());
    }

    /** Taxas usadas, na ordem do application.yml. */
    public List<Taxa> taxas() {
        return taxas;
    }

    /** Mantém só os materiais pedidos, na ordem pedida, e com eventos suficientes. */
    static List<Taxa> filtrar(Map<String, Taxa> todas, List<String> pedidos, int minEventos) {
        List<Taxa> resultado = new ArrayList<>();
        for (String codigo : pedidos) {
            Taxa t = todas.get(codigo);
            if (t != null && t.eventos() >= minEventos) {
                resultado.add(t);
            }
        }
        return List.copyOf(resultado);
    }

    static Map<String, Taxa> ler(Path arquivo) {
        if (!Files.exists(arquivo)) {
            throw new IllegalStateException("Arquivo não encontrado: " + arquivo.toAbsolutePath()
                    + ". Gere-o com: python scripts/calcular_taxas_enchente.py");
        }
        CSVFormat formato = CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true).setTrim(true).get();
        Map<String, Taxa> mapa = new HashMap<>();
        try (Reader leitor = Files.newBufferedReader(arquivo, StandardCharsets.UTF_8);
             CSVParser parser = CSVParser.parse(leitor, formato)) {
            for (CSVRecord r : parser) {
                if (r.get("taxa_por_casa").isBlank()) {
                    continue; // material sem nenhum evento com compra
                }
                mapa.put(r.get("material"), new Taxa(r.get("material"), r.get("categoria"), r.get("unidade"),
                        new BigDecimal(r.get("taxa_por_casa")), Integer.parseInt(r.get("eventos"))));
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Erro ao ler " + arquivo, e);
        }
        return mapa;
    }
}

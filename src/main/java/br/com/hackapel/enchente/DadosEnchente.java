package br.com.hackapel.enchente;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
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
import java.util.function.Function;

/**
 * Lê ao subir os arquivos gerados por scripts/gerar_enchente.py (o trabalho pesado de mapa,
 * ponto em polígono para 165 mil domicílios, fica no script; aqui só lemos o resultado).
 */
@Component
public class DadosEnchente {

    /** Um cenário com as casas atingidas, já contadas pelo script. */
    public record Cenario(String id, String nome, int casas, int dentroDique, int foraDique, int semCota) {
    }

    /**
     * Uma microrregião. latitude/longitude = centro do polígono (null para a linha
     * "Fora das microrregiões urbanas", que não tem polígono).
     */
    public record Microrregiao(String codigo, String nome, String macrorregiao, Double latitude, Double longitude,
                               int domicilios, Map<String, Integer> casasPorCenario) {
    }

    /** UBS, escola ou hospital, com a faixa de cota onde fica ("0-2", "2-4" ou "nenhuma"). */
    public record Equipamento(String tipo, String nome, String endereco, double latitude, double longitude,
                              String faixaCota, String local, String microrregiao, boolean alagadoEm2024) {
    }

    private final List<Cenario> cenarios;
    private final List<Microrregiao> microrregioes;
    private final List<Equipamento> equipamentos;
    private final String camadas;

    public DadosEnchente(EnchentePropriedades config) {
        this.cenarios = ler(config.arquivoCenarios(), r -> new Cenario(r.get("cenario"), r.get("nome"),
                inteiro(r, "casas"), inteiro(r, "dentro_dique"), inteiro(r, "fora_dique"), inteiro(r, "sem_cota")));
        List<String> ids = cenarios.stream().map(Cenario::id).toList();
        this.microrregioes = ler(config.arquivoMicrorregioes(), r -> {
            Map<String, Integer> porCenario = new LinkedHashMap<>();
            ids.forEach(id -> porCenario.put(id, inteiro(r, id)));
            return new Microrregiao(r.get("codigo"), r.get("microrregiao"), r.get("macrorregiao"),
                    decimal(r.get("latitude")), decimal(r.get("longitude")), inteiro(r, "domicilios"), porCenario);
        });
        this.equipamentos = ler(config.arquivoEquipamentos(), r -> new Equipamento(r.get("tipo"), r.get("nome"),
                r.get("endereco"), Double.parseDouble(r.get("latitude")), Double.parseDouble(r.get("longitude")),
                r.get("faixa_cota"), r.get("local"), r.get("microrregiao"), "sim".equals(r.get("alagado_2024"))));
        try {
            this.camadas = Files.readString(Path.of(config.arquivoCamadas()), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Arquivo de camadas não encontrado: " + config.arquivoCamadas()
                    + ". Gere-o com: python scripts/gerar_enchente.py", e);
        }
    }

    public List<Cenario> cenarios() {
        return cenarios;
    }

    public List<Microrregiao> microrregioes() {
        return microrregioes;
    }

    public List<Equipamento> equipamentos() {
        return equipamentos;
    }

    /** GeoJSON (FeatureCollection) com as cotas, as microrregiões e os equipamentos. */
    public String camadas() {
        return camadas;
    }

    private static <T> List<T> ler(String caminho, Function<CSVRecord, T> converter) {
        Path arquivo = Path.of(caminho);
        if (!Files.exists(arquivo)) {
            throw new IllegalStateException("Arquivo não encontrado: " + arquivo.toAbsolutePath()
                    + ". Gere-o com: python scripts/gerar_enchente.py");
        }
        CSVFormat formato = CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true).setTrim(true).get();
        List<T> lista = new ArrayList<>();
        try (Reader leitor = Files.newBufferedReader(arquivo, StandardCharsets.UTF_8);
             CSVParser parser = CSVParser.parse(leitor, formato)) {
            for (CSVRecord r : parser) {
                lista.add(converter.apply(r));
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Erro ao ler " + arquivo, e);
        }
        return List.copyOf(lista);
    }

    private static int inteiro(CSVRecord r, String coluna) {
        return Integer.parseInt(r.get(coluna));
    }

    private static Double decimal(String texto) {
        return texto == null || texto.isBlank() ? null : Double.valueOf(texto);
    }
}

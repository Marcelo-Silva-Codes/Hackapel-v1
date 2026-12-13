package br.com.hackapel.antes;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Lê dados/gerados/eventos_com_clima.csv (mesmo padrão do LeitorEventos). */
public final class LeitorEventosClima {

    private LeitorEventosClima() {
    }

    public static List<EventoClima> ler(Path arquivo) {
        if (!Files.exists(arquivo)) {
            throw new IllegalStateException("Arquivo não encontrado: " + arquivo.toAbsolutePath()
                    + ". Gere-o com: python scripts/gerar_eventos_clima.py");
        }
        CSVFormat formato = CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true).setTrim(true).get();
        List<EventoClima> lista = new ArrayList<>();
        try (Reader leitor = Files.newBufferedReader(arquivo, StandardCharsets.UTF_8);
             CSVParser parser = CSVParser.parse(leitor, formato)) {
            for (CSVRecord r : parser) {
                lista.add(new EventoClima(
                        LocalDate.parse(r.get("data")), r.get("municipio"), r.get("uf"), r.get("regiao"),
                        r.get("cod_ibge"), r.get("tipo"), Integer.parseInt(r.get("casas")),
                        Integer.parseInt(r.get("populacao")), r.get("estacao_codigo"),
                        Double.parseDouble(r.get("distancia_km")), Double.parseDouble(r.get("chuva_dia")),
                        Double.parseDouble(r.get("chuva_3d")), Double.parseDouble(r.get("rajada_max"))));
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Erro ao ler " + arquivo, e);
        }
        return List.copyOf(lista);
    }
}

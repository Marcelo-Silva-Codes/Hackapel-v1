package br.com.hackapel.dados;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Lê o CSV de eventos uma única vez, quando a aplicação sobe, e guarda a lista na memória.
 *
 * Por que na memória? São só ~15 mil linhas (~1,3 MB): cabem com folga, e o treino
 * do modelo precisa percorrer todas várias vezes. Sem banco de dados, por enquanto.
 *
 * @Component = o Spring cria um único objeto desta classe e o entrega a quem precisar
 * (injeção de dependência), em vez de cada classe criar o seu.
 */
@Component
public class LeitorEventos {

    private final List<Evento> eventos;

    /**
     * @param caminho vem de "previsao.arquivo-eventos" no application.properties,
     *                para trocar o arquivo sem mexer no código.
     */
    public LeitorEventos(@Value("${previsao.arquivo-eventos}") String caminho) {
        this.eventos = ler(Path.of(caminho));
    }

    /** Todos os eventos. A lista é imutável: ninguém consegue alterar os dados por engano. */
    public List<Evento> todos() {
        return eventos;
    }

    /**
     * Lê o arquivo e converte cada linha num {@link Evento}.
     * É "static" para os testes poderem chamar sem subir o Spring.
     */
    public static List<Evento> ler(Path arquivo) {
        if (!Files.exists(arquivo)) {
            // Mensagem clara em vez de um erro genérico: diz o que fazer.
            throw new IllegalStateException("Arquivo de eventos não encontrado: " + arquivo.toAbsolutePath()
                    + ". Gere-o com: python scripts/gerar_csv_eventos.py dados/<planilha do Atlas>.xlsx");
        }

        // Formato: primeira linha é o cabeçalho; campos acessados pelo nome da coluna.
        // A biblioteca trata os campos entre aspas (ex.: um nome com vírgula).
        CSVFormat formato = CSVFormat.DEFAULT.builder()
                .setHeader()
                .setSkipHeaderRecord(true)
                .setTrim(true)
                .get();

        List<Evento> lista = new ArrayList<>();
        try (Reader leitor = Files.newBufferedReader(arquivo, StandardCharsets.UTF_8);
             CSVParser parser = CSVParser.parse(leitor, formato)) {
            for (CSVRecord linha : parser) {
                lista.add(converter(linha));
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Erro ao ler " + arquivo, e);
        }
        return List.copyOf(lista);
    }

    private static Evento converter(CSVRecord linha) {
        try {
            return new Evento(
                    LocalDate.parse(linha.get("data")),
                    linha.get("municipio"),
                    linha.get("uf"),
                    linha.get("regiao"),
                    linha.get("cod_ibge"),
                    linha.get("tipo"),
                    linha.get("status"),
                    inteiro(linha.get("desalojados")),
                    inteiro(linha.get("desabrigados")),
                    inteiro(linha.get("casas_danificadas")),
                    inteiro(linha.get("casas_destruidas")),
                    Double.parseDouble(linha.get("valor_habitacao_rs_dez2024")));
        } catch (RuntimeException e) {
            // Diz em qual linha do arquivo está o problema, para corrigir rápido.
            throw new IllegalStateException("Linha " + linha.getRecordNumber() + " inválida no CSV de eventos: "
                    + linha, e);
        }
    }

    /** Campo vazio vira 0 (o Atlas deixa em branco quando não houve). */
    private static int inteiro(String valor) {
        return valor == null || valor.isBlank() ? 0 : Integer.parseInt(valor);
    }
}

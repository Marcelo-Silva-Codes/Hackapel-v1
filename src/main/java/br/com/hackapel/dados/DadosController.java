package br.com.hackapel.dados;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Endpoints sobre a base de dados (não sobre o modelo).
 * @RestController = cada método devolve um objeto que o Spring converte em JSON.
 */
@RestController
@RequestMapping("/api/dados")
public class DadosController {

    private final LeitorEventos leitor;

    // O Spring entrega aqui o LeitorEventos já carregado (injeção pelo construtor).
    public DadosController(LeitorEventos leitor) {
        this.leitor = leitor;
    }

    /** GET /api/dados/resumo: totais e estatísticas básicas da base. */
    @GetMapping("/resumo")
    public ResumoDados resumo() {
        return resumir(leitor.todos());
    }

    /** Separado do endpoint para poder ser testado com qualquer lista de eventos. */
    static ResumoDados resumir(List<Evento> eventos) {
        double[] casas = eventos.stream().mapToDouble(Evento::casas).toArray();
        return new ResumoDados(
                eventos.size(),
                contarPor(eventos, Evento::tipo),
                contarPor(eventos, Evento::regiao),
                Estatistica.mediana(casas),
                Estatistica.media(casas),
                eventos.stream().mapToInt(Evento::casas).max().orElse(0));
    }

    /** Conta eventos agrupando por um campo, e ordena do grupo maior para o menor. */
    private static Map<String, Long> contarPor(List<Evento> eventos, Function<Evento, String> campo) {
        Map<String, Long> contagem = eventos.stream()
                .collect(Collectors.groupingBy(campo, Collectors.counting()));
        // LinkedHashMap mantém a ordem de inserção, para o JSON sair ordenado.
        Map<String, Long> ordenado = new LinkedHashMap<>();
        contagem.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                .forEach(e -> ordenado.put(e.getKey(), e.getValue()));
        return ordenado;
    }
}

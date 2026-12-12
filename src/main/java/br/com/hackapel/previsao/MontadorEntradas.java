package br.com.hackapel.previsao;

import br.com.hackapel.dados.Evento;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Transforma um evento numa linha de números que a regressão linear entende.
 *
 * Entradas (nesta ordem):
 *   1. log(1 + desalojados)
 *   2. log(1 + desabrigados)
 *   3. uma coluna 0/1 para cada tipo, exceto enxurrada (a referência)
 *   4. uma coluna 0/1 para cada região, exceto Sul (a referência)
 *
 * Por que log? Os números são muito assimétricos (de 0 a dezenas de milhares). No log,
 * dobrar os desalojados soma sempre o mesmo tanto, seja de 10 para 20 ou de 1.000 para 2.000.
 * Isso combina com uma reta e impede que os eventos gigantes dominem o ajuste.
 * Usamos log(1 + x), e não log(x), porque x pode ser 0 e log(0) não existe.
 *
 * Por que deixar uma categoria de fora ("referência")? Todo evento tem exatamente um tipo.
 * Se houvesse uma coluna para cada tipo, elas sempre somariam 1, o mesmo que o intercepto,
 * e a regressão não teria solução única (colinearidade). Sem a coluna da referência, o peso
 * de cada tipo passa a significar "quanto este tipo difere de enxurrada".
 */
public final class MontadorEntradas {

    /** Tipos aceitos. O primeiro é a referência e não ganha coluna. */
    public static final List<String> TIPOS = List.of(
            "enxurrada", "chuva_intensa", "inundacao", "vendaval", "granizo", "alagamento", "tornado");

    /** Regiões aceitas, escritas como no Atlas. A primeira é a referência. */
    public static final List<String> REGIOES = List.of(
            "Sul", "Sudeste", "Nordeste", "Norte", "Centro-oeste");

    private final List<String> nomes;

    public MontadorEntradas() {
        List<String> n = new ArrayList<>();
        n.add("log(1+desalojados)");
        n.add("log(1+desabrigados)");
        TIPOS.subList(1, TIPOS.size()).forEach(t -> n.add("tipo=" + t));
        REGIOES.subList(1, REGIOES.size()).forEach(r -> n.add("regiao=" + r));
        this.nomes = List.copyOf(n);
    }

    /** Nome de cada entrada, na mesma ordem do vetor. Usado para mostrar os pesos. */
    public List<String> nomes() {
        return nomes;
    }

    /** Quantidade de entradas (sem contar o intercepto). */
    public int quantidade() {
        return nomes.size();
    }

    /** Vetor de entradas de um evento da base. */
    public double[] vetor(Evento e) {
        return vetor(e.tipo(), e.regiao(), e.desalojados(), e.desabrigados());
    }

    /** Vetor de entradas de um evento novo, informado pelo gestor. */
    public double[] vetor(String tipo, String regiao, int desalojados, int desabrigados) {
        String tipoOk = tipoCanonico(tipo)
                .orElseThrow(() -> new IllegalArgumentException("Tipo inválido: " + tipo));
        String regiaoOk = regiaoCanonica(regiao)
                .orElseThrow(() -> new IllegalArgumentException("Região inválida: " + regiao));

        double[] x = new double[nomes.size()];
        int i = 0;
        x[i++] = Math.log1p(desalojados);   // log1p(x) = log(1 + x), com boa precisão para x pequeno
        x[i++] = Math.log1p(desabrigados);
        for (String t : TIPOS.subList(1, TIPOS.size())) {
            x[i++] = t.equals(tipoOk) ? 1 : 0;      // one-hot: 1 só na coluna do tipo do evento
        }
        for (String r : REGIOES.subList(1, REGIOES.size())) {
            x[i++] = r.equals(regiaoOk) ? 1 : 0;
        }
        return x;
    }

    /** Aceita o tipo sem diferenciar maiúsculas, acentos ou espaços ("Chuva intensa" -> chuva_intensa). */
    public static Optional<String> tipoCanonico(String tipo) {
        if (tipo == null) {
            return Optional.empty();
        }
        String chave = simplificar(tipo).replace(' ', '_');
        return TIPOS.stream().filter(t -> t.equals(chave)).findFirst();
    }

    /** Aceita a região sem diferenciar maiúsculas ou acentos ("centro-oeste" -> Centro-oeste). */
    public static Optional<String> regiaoCanonica(String regiao) {
        if (regiao == null) {
            return Optional.empty();
        }
        String chave = simplificar(regiao);
        return REGIOES.stream().filter(r -> simplificar(r).equals(chave)).findFirst();
    }

    /** Remove acentos, espaços nas pontas e passa para minúsculas. */
    private static String simplificar(String texto) {
        String semAcento = Normalizer.normalize(texto.trim(), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return semAcento.toLowerCase(Locale.ROOT);
    }
}

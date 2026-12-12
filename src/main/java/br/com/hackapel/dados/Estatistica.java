package br.com.hackapel.dados;

import java.util.Arrays;

/**
 * Contas estatísticas simples, escritas à mão para ficarem fáceis de explicar.
 */
public final class Estatistica {

    private Estatistica() {
        // Classe só de métodos estáticos: não faz sentido criar objetos dela.
    }

    /** Média aritmética: soma dividida pela quantidade. */
    public static double media(double[] valores) {
        exigirValores(valores);
        double soma = 0;
        for (double v : valores) {
            soma += v;
        }
        return soma / valores.length;
    }

    /**
     * Mediana: o valor do meio depois de ordenar. Com quantidade par, a média dos dois do meio.
     *
     * Por que olhar a mediana? Os dados de casas são muito assimétricos (a maioria dos eventos
     * tem poucas dezenas de casas, mas alguns têm milhares). A média é puxada para cima pelos
     * eventos gigantes; a mediana mostra o evento "típico".
     */
    public static double mediana(double[] valores) {
        return quantil(valores, 0.5);
    }

    /**
     * Quantil q (0 a 1): o valor abaixo do qual fica a fração q dos dados.
     * Ex.: quantil 0,1 = 10% dos valores são menores que ele.
     *
     * Usa interpolação linear entre as duas posições vizinhas (o mesmo método padrão
     * do Excel e do numpy), para o resultado não "pular" de um valor para outro.
     */
    public static double quantil(double[] valores, double q) {
        exigirValores(valores);
        if (q < 0 || q > 1) {
            throw new IllegalArgumentException("O quantil deve estar entre 0 e 1: " + q);
        }
        double[] ordenados = valores.clone(); // não altera o vetor original
        Arrays.sort(ordenados);
        double posicao = q * (ordenados.length - 1);
        int abaixo = (int) Math.floor(posicao);
        int acima = (int) Math.ceil(posicao);
        double fracao = posicao - abaixo;
        return ordenados[abaixo] + fracao * (ordenados[acima] - ordenados[abaixo]);
    }

    private static void exigirValores(double[] valores) {
        if (valores == null || valores.length == 0) {
            throw new IllegalArgumentException("É preciso ao menos um valor.");
        }
    }
}

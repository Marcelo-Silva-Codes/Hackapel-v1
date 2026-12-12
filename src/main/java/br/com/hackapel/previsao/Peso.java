package br.com.hackapel.previsao;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Um peso aprendido pelo modelo, com o nome da entrada e uma frase dizendo como lê-lo.
 *
 * @param entrada nome da entrada (ex.: "tipo=vendaval")
 * @param valor   peso na escala log
 * @param comoLer interpretação em português, para o gestor e para a banca
 */
public record Peso(String entrada, double valor, String comoLer) {

    private static final Locale PT_BR = Locale.of("pt", "BR");

    /** Monta a lista de pesos (intercepto primeiro) a partir do modelo treinado. */
    public static List<Peso> listar(ModeloLinear modelo, MontadorEntradas montador) {
        List<Peso> pesos = new ArrayList<>();
        String referencia = MontadorEntradas.TIPOS.get(0) + " no " + MontadorEntradas.REGIOES.get(0);

        pesos.add(new Peso("intercepto", modelo.intercepto(), String.format(PT_BR,
                "Ponto de partida: %s, sem desalojados nem desabrigados, prevê cerca de %.1f casas.",
                referencia, Math.expm1(modelo.intercepto()))));

        double[] w = modelo.pesosDasEntradas();
        List<String> nomes = montador.nomes();
        for (int i = 0; i < w.length; i++) {
            pesos.add(new Peso(nomes.get(i), w[i], interpretar(nomes.get(i), w[i])));
        }
        return pesos;
    }

    /**
     * Como o alvo está em log, os pesos viram fatores de MULTIPLICAÇÃO nas casas:
     *   - entrada em log (desalojados): dobrar a entrada multiplica as casas por 2^peso;
     *   - entrada 0/1 (tipo, região): ser daquela categoria multiplica as casas por e^peso,
     *     em relação à referência (enxurrada / Sul), com o resto igual.
     * São aproximações, porque o alvo é log(1 + casas), e não log(casas).
     */
    private static String interpretar(String nome, double peso) {
        if (nome.startsWith("log(1+")) {
            String variavel = nome.substring("log(1+".length(), nome.length() - 1);
            return String.format(PT_BR, "Dobrar os %s multiplica as casas previstas por cerca de %.2f.",
                    variavel, Math.pow(2, peso));
        }
        String[] partes = nome.split("=", 2);
        String referencia = partes[0].equals("tipo") ? MontadorEntradas.TIPOS.get(0) : MontadorEntradas.REGIOES.get(0);
        return String.format(PT_BR, "%s prevê cerca de %.2f vez(es) as casas de %s, com o resto igual.",
                partes[1], Math.exp(peso), referencia);
    }
}

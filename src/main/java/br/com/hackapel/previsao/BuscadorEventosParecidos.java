package br.com.hackapel.previsao;

import br.com.hackapel.dados.Evento;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Encontra os eventos passados mais parecidos com um evento novo.
 *
 * Como medimos "parecido":
 *   1. Usamos as MESMAS entradas do modelo (log dos desalojados e desabrigados, tipo, região).
 *   2. Padronizamos cada entrada (z-score): (valor - média) / desvio padrão. Sem isso, uma
 *      entrada com números maiores dominaria a distância só por causa da escala.
 *   3. Distância euclidiana: raiz da soma das diferenças ao quadrado entre os dois vetores.
 *   4. Primeiro os eventos do MESMO tipo (um granizo se compara melhor com outro granizo);
 *      se houver menos que o pedido, completa com os de outros tipos.
 */
@Component
public class BuscadorEventosParecidos {

    private final List<Evento> eventos;
    private final MontadorEntradas montador;
    private final double[] medias;
    private final double[] desvios;
    private final double[][] padronizados; // vetor padronizado de cada evento, calculado uma vez

    public BuscadorEventosParecidos(ModeloPrevisao modelo) {
        this.eventos = modelo.eventos();
        this.montador = modelo.montador();

        int n = eventos.size();
        int k = montador.quantidade();
        double[][] brutos = new double[n][];
        for (int i = 0; i < n; i++) {
            brutos[i] = montador.vetor(eventos.get(i));
        }

        // Média e desvio padrão de cada coluna.
        medias = new double[k];
        desvios = new double[k];
        for (int c = 0; c < k; c++) {
            double soma = 0;
            for (double[] v : brutos) {
                soma += v[c];
            }
            medias[c] = soma / n;
            double somaQuad = 0;
            for (double[] v : brutos) {
                somaQuad += Math.pow(v[c] - medias[c], 2);
            }
            double desvio = Math.sqrt(somaQuad / n);
            desvios[c] = desvio > 0 ? desvio : 1; // coluna constante: evita divisão por zero
        }

        padronizados = new double[n][];
        for (int i = 0; i < n; i++) {
            padronizados[i] = padronizar(brutos[i]);
        }
    }

    /**
     * @param tipo        tipo já validado (forma canônica)
     * @param entradas    vetor de entradas do evento novo (do MontadorEntradas)
     * @param quantidade  quantos eventos devolver
     */
    public List<EventoParecido> buscar(String tipo, double[] entradas, int quantidade) {
        double[] alvo = padronizar(entradas);

        List<EventoParecido> mesmoTipo = new ArrayList<>();
        List<EventoParecido> outrosTipos = new ArrayList<>();
        for (int i = 0; i < eventos.size(); i++) {
            EventoParecido p = EventoParecido.de(eventos.get(i), distancia(alvo, padronizados[i]));
            (eventos.get(i).tipo().equals(tipo) ? mesmoTipo : outrosTipos).add(p);
        }

        Comparator<EventoParecido> maisPerto = Comparator.comparingDouble(EventoParecido::distancia);
        mesmoTipo.sort(maisPerto);
        outrosTipos.sort(maisPerto);

        List<EventoParecido> resultado = new ArrayList<>(mesmoTipo.subList(0, Math.min(quantidade, mesmoTipo.size())));
        for (int i = 0; resultado.size() < quantidade && i < outrosTipos.size(); i++) {
            resultado.add(outrosTipos.get(i));
        }
        return resultado;
    }

    private double[] padronizar(double[] v) {
        double[] z = new double[v.length];
        for (int c = 0; c < v.length; c++) {
            z[c] = (v[c] - medias[c]) / desvios[c];
        }
        return z;
    }

    private static double distancia(double[] a, double[] b) {
        double soma = 0;
        for (int c = 0; c < a.length; c++) {
            soma += Math.pow(a[c] - b[c], 2);
        }
        return Math.sqrt(soma);
    }
}

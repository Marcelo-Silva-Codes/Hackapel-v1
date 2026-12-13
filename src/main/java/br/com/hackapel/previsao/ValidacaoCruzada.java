package br.com.hackapel.previsao;

import br.com.hackapel.dados.Estatistica;
import br.com.hackapel.dados.Evento;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Validação cruzada k-fold: mede o erro do modelo em eventos que ele NUNCA viu no treino.
 *
 * Passo a passo (k = 5):
 *   1. Embaralha os eventos com uma semente fixa (sempre a mesma ordem, resultado reproduzível).
 *   2. Divide em 5 grupos de tamanho parecido.
 *   3. Para cada grupo: treina com os outros 4 e prevê os eventos do grupo que ficou de fora.
 *   4. No fim, cada evento tem exatamente uma previsão "honesta", feita por um modelo que
 *      não o conhecia. As métricas são calculadas sobre essas previsões.
 *
 * Por que não medir no próprio treino? O modelo se ajusta aos dados que viu, então o erro
 * no treino sai otimista. Testar em dados de fora simula um evento novo de verdade.
 *
 * Também calcula:
 *   - o "chute da mediana" (prever sempre a mediana de casas do treino), como base de comparação:
 *     se o modelo não ganhar dele, não está servindo para nada;
 *   - a cobertura da faixa: em quantos % dos eventos de fora o valor real caiu dentro da
 *     faixa [mínimo, máximo] prevista para ele.
 */
public final class ValidacaoCruzada {

    private ValidacaoCruzada() {
    }

    /**
     * @param coberturaFaixa fração (0 a 1) dos eventos cujo valor real caiu dentro da faixa
     *                       prevista; o esperado é perto de 0,80 (de 10% a 90%)
     * @param residuosLog    real - previsto, em log(1+casas), de cada evento fora do treino.
     *                       São usados para montar a faixa das previsões novas.
     */
    public record Resultado(
            int partes,
            long semente,
            MetricasValidacao modelo,
            MetricasValidacao chuteMediana,
            double coberturaFaixa,
            double[] residuosLog) {
    }

    public static Resultado validar(List<Evento> eventos, MontadorEntradas montador, int partes, long semente) {
        int n = eventos.size();

        // 1. Embaralha as posições (não a lista original) com semente fixa.
        List<Integer> ordem = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            ordem.add(i);
        }
        Collections.shuffle(ordem, new Random(semente));

        // Pré-calcula entradas e alvo de todos os eventos uma vez só.
        double[][] x = new double[n][];
        double[] yLog = new double[n];
        for (int i = 0; i < n; i++) {
            x[i] = montador.vetor(eventos.get(i));
            yLog[i] = Math.log1p(eventos.get(i).casas());
        }

        double[] previstoLogModelo = new double[n];
        double[] previstoLogMediana = new double[n];
        int dentroDaFaixa = 0;

        // 2 e 3. O evento na posição p do embaralhamento vai para o grupo p % partes.
        for (int grupo = 0; grupo < partes; grupo++) {
            List<Integer> treino = new ArrayList<>();
            List<Integer> teste = new ArrayList<>();
            for (int p = 0; p < n; p++) {
                (p % partes == grupo ? teste : treino).add(ordem.get(p));
            }

            double[][] xTreino = new double[treino.size()][];
            double[] yTreino = new double[treino.size()];
            double[] casasTreino = new double[treino.size()];
            for (int j = 0; j < treino.size(); j++) {
                int i = treino.get(j);
                xTreino[j] = x[i];
                yTreino[j] = yLog[i];
                casasTreino[j] = eventos.get(i).casas();
            }

            ModeloLinear modelo = ModeloLinear.treinar(xTreino, yTreino);
            // A mediana também é calculada só com o treino, para a comparação ser justa.
            double medianaLog = Math.log1p(Estatistica.mediana(casasTreino));

            // Quantis da faixa calculados SEM o grupo de teste: usamos os erros do modelo deste
            // grupo nos próprios eventos de treino. Assim a conferência da faixa também é honesta.
            // (Erros no treino tendem a ser um pouco menores, então a cobertura pode sair um
            // pouco abaixo de 80%: a conferência fica mais exigente, não mais fácil.)
            double[] residuosTreino = new double[treino.size()];
            for (int j = 0; j < treino.size(); j++) {
                residuosTreino[j] = yTreino[j] - modelo.prever(xTreino[j]);
            }
            double q10 = Estatistica.quantil(residuosTreino, Faixa.QUANTIL_INFERIOR);
            double q90 = Estatistica.quantil(residuosTreino, Faixa.QUANTIL_SUPERIOR);

            for (int i : teste) {
                previstoLogModelo[i] = modelo.prever(x[i]);
                previstoLogMediana[i] = medianaLog;
                if (Faixa.de(previstoLogModelo[i], q10, q90).contem(eventos.get(i).casas())) {
                    dentroDaFaixa++;
                }
            }
        }

        // 4. Métricas sobre as previsões fora do treino.
        double[] residuos = new double[n];
        for (int i = 0; i < n; i++) {
            residuos[i] = yLog[i] - previstoLogModelo[i];
        }
        return new Resultado(partes, semente,
                metricas(yLog, previstoLogModelo),
                metricas(yLog, previstoLogMediana),
                (double) dentroDaFaixa / n,
                residuos);
    }

    /**
     * Calcula as métricas comparando valores reais e previstos (ambos em log(1+casas)).
     * Para os erros em casas, voltamos da escala log com expm1(v) = e^v - 1.
     */
    public static MetricasValidacao metricas(double[] realLog, double[] previstoLog) {
        int n = realLog.length;
        double[] erroAbs = new double[n];
        double[] erroRel = new double[n];
        double somaQuadResiduos = 0;
        double somaQuadTotal = 0;
        double mediaLog = Estatistica.media(realLog);

        for (int i = 0; i < n; i++) {
            double real = Math.expm1(realLog[i]);
            double previsto = Math.max(0, Math.expm1(previstoLog[i])); // casas negativas não existem
            erroAbs[i] = Math.abs(previsto - real);
            // Todos os eventos da base têm ao menos 1 casa, então não há divisão por zero.
            erroRel[i] = erroAbs[i] / real;

            somaQuadResiduos += Math.pow(realLog[i] - previstoLog[i], 2);
            somaQuadTotal += Math.pow(realLog[i] - mediaLog, 2);
        }

        return new MetricasValidacao(
                Estatistica.media(erroAbs),
                Estatistica.mediana(erroAbs),
                Estatistica.mediana(erroRel),
                // R² = 1 - (erro do método) / (erro de chutar sempre a média)
                1 - somaQuadResiduos / somaQuadTotal);
    }
}

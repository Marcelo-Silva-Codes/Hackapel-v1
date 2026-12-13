package br.com.hackapel.antes;

import com.oracle.labs.mlrg.olcut.util.Pair;
import org.tribuo.Model;
import org.tribuo.MutableDataset;
import org.tribuo.impl.ArrayExample;
import org.tribuo.provenance.SimpleDataSourceProvenance;
import org.tribuo.regression.RegressionFactory;
import org.tribuo.regression.Regressor;
import org.tribuo.regression.xgboost.XGBoostRegressionTrainer;

import java.util.List;
import java.util.Map;

/**
 * Gradient Boosting (XGBoost via Tribuo) que prevê log(1 + casas).
 *
 * Como funciona o Gradient Boosting, em resumo:
 *   1. começa com uma previsão simples (a média);
 *   2. treina uma árvore de decisão pequena para prever o ERRO que sobrou;
 *   3. soma uma fração dessa árvore à previsão (taxa de aprendizado) e repete.
 * Depois de centenas de árvores, cada uma corrigindo um pouco o erro das anteriores, o modelo
 * captura relações que uma reta não captura (ex.: rajada só importa acima de certo valor,
 * granizo importa mais em algumas regiões).
 *
 * Diferente da regressão linear, não há "um peso por entrada"; para explicar, usamos a
 * importância de cada entrada (quanto ela ajudou a reduzir o erro nas árvores).
 */
public final class ModeloAntes {

    /** Parâmetros fixos e conservadores (árvores rasas, taxa baixa) para não decorar os dados. */
    static final int ARVORES = 300;
    static final double TAXA_APRENDIZADO = 0.05;
    static final int PROFUNDIDADE = 4;
    static final double PESO_MINIMO_FOLHA = 5;
    static final double AMOSTRA_LINHAS = 0.8;
    static final double AMOSTRA_COLUNAS = 0.8;
    static final long SEMENTE = 42L;

    private static final RegressionFactory FABRICA = new RegressionFactory();
    private static final String SAIDA = "log1p_casas";

    private final Model<Regressor> modelo;
    private final String[] nomes;

    private ModeloAntes(Model<Regressor> modelo, String[] nomes) {
        this.modelo = modelo;
        this.nomes = nomes;
    }

    /** Treina com uma linha de entradas por evento e o alvo log(1+casas) de cada um. */
    public static ModeloAntes treinar(List<String> nomesEntradas, double[][] entradas, double[] alvoLog) {
        String[] nomes = nomesEntradas.toArray(String[]::new);
        MutableDataset<Regressor> dados = new MutableDataset<>(
                new SimpleDataSourceProvenance("eventos_com_clima", FABRICA), FABRICA);
        for (int i = 0; i < entradas.length; i++) {
            dados.add(new ArrayExample<>(new Regressor(SAIDA, alvoLog[i]), nomes, entradas[i]));
        }
        XGBoostRegressionTrainer treinador = new XGBoostRegressionTrainer(
                XGBoostRegressionTrainer.RegressionType.LINEAR, ARVORES, TAXA_APRENDIZADO, 0.0, PROFUNDIDADE,
                PESO_MINIMO_FOLHA, AMOSTRA_LINHAS, AMOSTRA_COLUNAS,
                1.0,      // lambda: regularização L2 (padrão do XGBoost)
                0.0,      // alpha: regularização L1 (desligada)
                1,        // 1 thread: resultado idêntico a cada execução
                true,     // silencioso: sem log do XGBoost no console
                SEMENTE);
        return new ModeloAntes(treinador.train(dados), nomes);
    }

    /** Previsão em log(1 + casas). */
    public double preverLog(double[] entradas) {
        ArrayExample<Regressor> exemplo = new ArrayExample<>(new Regressor(SAIDA, Double.NaN), nomes, entradas);
        return modelo.predict(exemplo).getOutput().getValues()[0];
    }

    /**
     * As entradas mais importantes, da mais para a menos importante, como "nome: valor".
     * Para o XGBoost no Tribuo, o valor é quantas vezes a entrada foi usada para dividir os dados
     * nas árvores ("weight"). Entradas numéricas (população, chuva) tendem a aparecer mais que as
     * de 0/1 (tipo, região), porque oferecem mais pontos de corte.
     */
    public List<String> importancias(int quantas) {
        Map<String, List<Pair<String, Double>>> top = modelo.getTopFeatures(quantas);
        return top.values().stream().findFirst().orElse(List.of()).stream()
                .map(p -> String.format(java.util.Locale.ROOT, "%s: %.3f", p.getA(), p.getB()))
                .toList();
    }
}

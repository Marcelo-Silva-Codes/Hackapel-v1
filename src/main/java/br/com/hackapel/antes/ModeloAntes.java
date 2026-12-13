package br.com.hackapel.antes;

import com.oracle.labs.mlrg.olcut.util.Pair;
import org.tribuo.Model;
import org.tribuo.MutableDataset;
import org.tribuo.impl.ArrayExample;
import org.tribuo.provenance.SimpleDataSourceProvenance;
import org.tribuo.regression.RegressionFactory;
import org.tribuo.regression.Regressor;
import org.tribuo.regression.xgboost.XGBoostRegressionTrainer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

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
 *
 * REGRA DE MONOTONIA (monotone_constraints do XGBoost): chuva, rajada, população e histórico de
 * casas do município só podem AUMENTAR a previsão. Sem ela, testado para Pelotas, o modelo previa
 * 192 casas com 0 mm de chuva e 95 com 100 mm (as árvores aprendiam ruído dos poucos eventos com
 * clima). Com ela: 106 casas com 0 mm, 116 com 100 mm, 381 com 300 mm. É conhecimento do domínio
 * que entra no modelo: ninguém espera menos casas danificadas com mais chuva.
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

    /** Entradas que só podem aumentar a previsão (ver a regra de monotonia acima). */
    static final Set<String> SO_AUMENTAM = Set.of("chuva_dia_mm", "chuva_3d_mm", "rajada_max_ms",
            "log(1+populacao)", "historico_media_log_casas");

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
        // Mesmos parâmetros de antes, passados pelo mapa do XGBoost para incluir a regra de monotonia.
        Map<String, Object> p = new HashMap<>();
        p.put("objective", "reg:squarederror");
        p.put("eta", TAXA_APRENDIZADO);
        p.put("max_depth", PROFUNDIDADE);
        p.put("min_child_weight", PESO_MINIMO_FOLHA);
        p.put("subsample", AMOSTRA_LINHAS);
        p.put("colsample_bytree", AMOSTRA_COLUNAS);
        p.put("lambda", 1.0);   // regularização L2 (padrão do XGBoost)
        p.put("alpha", 0.0);    // regularização L1 (desligada)
        p.put("nthread", 1);    // 1 thread: resultado idêntico a cada execução
        p.put("seed", SEMENTE);
        p.put("verbosity", 0);  // silencioso
        p.put("monotone_constraints", restricoes(nomesEntradas));
        XGBoostRegressionTrainer treinador =
                new XGBoostRegressionTrainer(XGBoostRegressionTrainer.RegressionType.LINEAR, ARVORES, p);
        return new ModeloAntes(treinador.train(dados), nomes);
    }

    /**
     * "(1,1,0,...)": 1 = só aumenta, 0 = livre. O Tribuo numera as entradas em ordem alfabética do nome,
     * então a lista segue essa ordem (conferido: com ela, mais chuva passou a dar mais casas).
     */
    static String restricoes(List<String> nomesEntradas) {
        List<String> ordem = new ArrayList<>(nomesEntradas);
        Collections.sort(ordem);
        return "(" + String.join(",", ordem.stream().map(n -> SO_AUMENTAM.contains(n) ? "1" : "0").toList()) + ")";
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

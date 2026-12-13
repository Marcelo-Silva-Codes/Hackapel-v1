package br.com.hackapel.antes;

import org.junit.jupiter.api.Test;
import org.tribuo.Example;
import org.tribuo.Model;
import org.tribuo.MutableDataset;
import org.tribuo.Prediction;
import org.tribuo.impl.ArrayExample;
import org.tribuo.provenance.SimpleDataSourceProvenance;
import org.tribuo.regression.RegressionFactory;
import org.tribuo.regression.Regressor;
import org.tribuo.regression.xgboost.XGBoostRegressionTrainer;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Teste rápido: o XGBoost (biblioteca nativa) carrega neste computador (Windows, JDK 24)?
 * Treina com 40 linhas em que y = 2·x e confere se a previsão chega perto.
 */
class TribuoXGBoostTest {

    @Test
    void xgboostTreinaEPreve() {
        MutableDataset<Regressor> dados = new MutableDataset<>(
                new SimpleDataSourceProvenance("teste", new RegressionFactory()), new RegressionFactory());
        for (int i = 0; i < 40; i++) {
            dados.add(new ArrayExample<>(new Regressor("y", 2.0 * i), new String[]{"x"}, new double[]{i}));
        }
        XGBoostRegressionTrainer treinador = new XGBoostRegressionTrainer(50);
        Model<Regressor> modelo = treinador.train(dados);

        Example<Regressor> novo = new ArrayExample<>(new Regressor("y", Double.NaN), new String[]{"x"}, new double[]{20});
        Prediction<Regressor> p = modelo.predict(novo);
        assertThat(p.getOutput().getValues()[0]).isBetween(30.0, 50.0);
    }
}

package br.com.hackapel.previsao;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Map;
import java.util.TreeMap;

/**
 * Quantidade de cada material por casa atingida, lida do application.properties:
 *
 *   previsao.taxa.telhas=40
 *   previsao.taxa.lonas=2
 *
 * O Spring junta todas as linhas "previsao.taxa.*" neste mapa (nome do material -> taxa).
 * Para incluir um material novo basta uma linha nova no arquivo, sem mexer no código.
 *
 * ATENÇÃO: hoje as taxas são ESTIMATIVAS (ver docs/pendencias.md). Quando houver dados de
 * compras (LicitaCon/PNCP), elas serão calculadas a partir das compras reais.
 */
@ConfigurationProperties(prefix = "previsao")
public record TaxasMateriais(Map<String, Double> taxa) {

    /** Texto que acompanha toda resposta com materiais. */
    public static final String AVISO = "As taxas de material por casa são estimativas e precisam ser "
            + "confirmadas com a Defesa Civil; ainda não foram calculadas a partir de compras reais.";

    public TaxasMateriais {
        // Ordem alfabética, para a resposta sair sempre na mesma ordem. Sem taxas = mapa vazio.
        taxa = taxa == null ? Map.of() : new TreeMap<>(taxa);
    }
}

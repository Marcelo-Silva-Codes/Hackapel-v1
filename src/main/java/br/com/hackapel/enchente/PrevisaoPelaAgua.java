package br.com.hackapel.enchente;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * Previsão de CASAS ATINGIDAS pelo nível da água e de DIAS DE ATENDIMENTO pela chuva.
 *
 * Por quê este modelo (e não o XGBoost treinado com o Brasil todo): em Pelotas a enchente é água que
 * sobe pela Lagoa e pelo São Gonçalo. O XGBoost não conhece o nível do rio e, testado para Pelotas,
 * previa ~100 casas e MENOS casas com MAIS chuva. Aqui, cada régua tem dois pontos reais:
 *   - o nível em que ainda não há casas alagadas (São Gonçalo 2,10 m; Lagoa 1,70 m);
 *   - o pico de 2024, com 10.680 casas na mancha (São Gonçalo 3,04–3,10 m; Lagoa 2,88 m).
 * Entre eles, as casas crescem em linha reta (cada centímetro muda a previsão). Acima do pico, a reta
 * continua até o limite do mapa de cotas (38.166 casas abaixo de 4 m).
 *
 * Simplificação assumida (para a banca): as casas não estão distribuídas por igual em altitude, mas não
 * temos altitude casa a casa (só as faixas 0–2 m e 2–4 m do decreto). A reta é a hipótese mais simples
 * que passa pelos dois pontos reais.
 */
@Component
public class PrevisaoPelaAgua {

    /**
     * @param base       "sao_goncalo" ou "lagoa": qual régua decidiu
     * @param nivelAguaM o nível informado dessa régua
     * @param casas      valor central (mediana dos picos publicados de 2024)
     * @param casasMin   com o pico mais alto publicado (menos casas por centímetro)
     * @param casasMax   com o pico mais baixo publicado
     */
    public record Estimativa(String base, double nivelAguaM, int casas, int casasMin, int casasMax) {
    }

    private final EnchentePropriedades config;

    public PrevisaoPelaAgua(EnchentePropriedades config) {
        this.config = config;
    }

    /**
     * Estimativa pelas réguas informadas. Com as duas, vale a que indica MAIS casas (na dúvida, sobra).
     * null se nenhuma régua foi informada.
     */
    public Estimativa estimar(Double saoGoncaloM, Double lagoaM) {
        EnchentePropriedades.PrevisaoAgua p = config.previsaoAgua();
        Estimativa sg = saoGoncaloM == null ? null : pelaRegua("sao_goncalo", saoGoncaloM, p.saoGoncalo());
        Estimativa lagoa = lagoaM == null ? null : pelaRegua("lagoa", lagoaM, p.lagoa());
        if (sg == null) return lagoa;
        if (lagoa == null) return sg;
        return lagoa.casas() > sg.casas() ? lagoa : sg;
    }

    Estimativa pelaRegua(String base, double nivel, EnchentePropriedades.Regua regua) {
        List<BigDecimal> picos = regua.pico2024M().stream().sorted().toList();
        BigDecimal mediana = picos.get(picos.size() / 2);
        return new Estimativa(base, nivel,
                casas(nivel, regua.semCasasM(), mediana),
                casas(nivel, regua.semCasasM(), picos.get(picos.size() - 1)),
                casas(nivel, regua.semCasasM(), picos.get(0)));
    }

    /** 10.680 × (nível − semCasas) ÷ (pico − semCasas), para cima, entre 0 e o limite do mapa. */
    int casas(double nivel, BigDecimal semCasas, BigDecimal pico) {
        BigDecimal subida = BigDecimal.valueOf(nivel).subtract(semCasas);
        if (subida.signum() <= 0) return 0;
        BigDecimal casas = BigDecimal.valueOf(config.referencia().casas()).multiply(subida)
                .divide(pico.subtract(semCasas), 0, RoundingMode.CEILING);
        return casas.min(BigDecimal.valueOf(config.previsaoAgua().casasMaximas())).intValueExact();
    }

    /** Dias de atendimento: 15 até 50 mm; cada 50 mm a mais (ou fração) soma 5 dias. */
    public int dias(Double chuvaMm) {
        EnchentePropriedades.Chuva c = config.previsaoAgua().chuva();
        int base = config.familias().dias();
        if (chuvaMm == null || chuvaMm <= c.ateMm()) return base;
        int blocos = (int) Math.ceil((chuvaMm - c.ateMm()) / c.aCadaMm());
        return base + blocos * c.diasExtra();
    }
}

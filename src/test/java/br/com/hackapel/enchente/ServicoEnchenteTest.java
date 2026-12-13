package br.com.hackapel.enchente;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

/** Contas e regras do plano de enchente, sem subir o Spring. */
class ServicoEnchenteTest {

    @Test
    void fatorDeEscalaECasasDoCenarioSobreAsDe2024() {
        assertThat(ServicoEnchente.fator(10680, 10680)).isEqualTo(1.0);
        assertThat(ServicoEnchente.fator(38166, 10680)).isCloseTo(3.5736, within(1e-4));
    }

    @Test
    void igual2024DevolveExatamenteOsValoresDe2024() {
        assertThat(ServicoEnchente.escalar(683, 10680, 10680)).isEqualTo(683);
        assertThat(ServicoEnchente.escalar(170, 10680, 10680)).isEqualTo(170);
    }

    @Test
    void escalaArredondaParaCima() {
        // 170 colchões × 38.166 ÷ 10.680 = 607,51... -> 608 (não falta colchão)
        assertThat(ServicoEnchente.escalar(170, 38166, 10680)).isEqualTo(608);
        // 6 rolos × 2.480 ÷ 10.680 = 1,39... -> 2
        assertThat(ServicoEnchente.escalar(6, 2480, 10680)).isEqualTo(2);
        // divisão exata não sobe: 1.000 × 5.340 ÷ 10.680 = 500
        assertThat(ServicoEnchente.escalar(1000, 5340, 10680)).isEqualTo(500);
    }

    @Test
    void regrasDosCenarios() {
        String fora = "Fora do Dique";
        String dentro = "Dentro do Dique";
        // casa na faixa 2–4 m dentro do dique: só alaga se o dique falhar
        assertThat(RegrasCenario.atinge("abaixo_4", "2-4", dentro, false)).isTrue();
        assertThat(RegrasCenario.atinge("abaixo_4_fora_dique", "2-4", dentro, false)).isFalse();
        assertThat(RegrasCenario.atinge("cota_0_2", "2-4", dentro, false)).isFalse();
        // faixa 0–2 m fora do dique: entra em todos os cenários de cota
        assertThat(RegrasCenario.atinge("cota_0_2_fora_dique", "0-2", fora, false)).isTrue();
        assertThat(RegrasCenario.atinge("abaixo_4_fora_dique", "0-2", fora, false)).isTrue();
        // fora das cotas: só igual_2024, se alagou
        assertThat(RegrasCenario.atinge("abaixo_4", "nenhuma", "", true)).isFalse();
        assertThat(RegrasCenario.atinge("igual_2024", "nenhuma", "", true)).isTrue();
        assertThatThrownBy(() -> RegrasCenario.atinge("tsunami", "0-2", fora, false))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void haversine() {
        assertThat(ServicoEnchente.distanciaKm(0, 0, 1, 0)).isCloseTo(111.19, within(0.01));
    }
}

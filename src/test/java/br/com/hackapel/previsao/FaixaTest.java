package br.com.hackapel.previsao;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class FaixaTest {

    @Test
    void aplicaOsQuantisNaEscalaLogEVoltaParaCasas() {
        // Previsão de 99 casas: log(1+99) = log(100). Quantis -log(2) e +log(2) em log
        // dividem e multiplicam (1 + casas) por 2: 100/2 - 1 = 49 e 100*2 - 1 = 199.
        Faixa f = Faixa.de(Math.log(100), -Math.log(2), Math.log(2));
        assertThat(f.previsto()).isEqualTo(99);
        assertThat(f.minimo()).isEqualTo(49);
        assertThat(f.maximo()).isEqualTo(199);
    }

    @Test
    void faixaNaoESimetricaEmCasas() {
        Faixa f = Faixa.de(Math.log(100), -Math.log(2), Math.log(2));
        // 50 casas abaixo, 100 acima: o erro é proporcional, então o máximo fica mais longe.
        assertThat(f.previsto() - f.minimo()).isLessThan(f.maximo() - f.previsto());
    }

    @Test
    void minimoNuncaENegativo() {
        Faixa f = Faixa.de(0.1, -5, 1);
        assertThat(f.minimo()).isZero();
    }

    @Test
    void contemIncluiAsBordas() {
        Faixa f = new Faixa(10, 5, 20);
        assertThat(f.contem(5)).isTrue();
        assertThat(f.contem(20)).isTrue();
        assertThat(f.contem(4)).isFalse();
        assertThat(f.contem(21)).isFalse();
    }
}

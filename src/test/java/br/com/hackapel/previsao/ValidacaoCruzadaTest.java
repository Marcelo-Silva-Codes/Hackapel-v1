package br.com.hackapel.previsao;

import br.com.hackapel.dados.Evento;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class ValidacaoCruzadaTest {

    private final MontadorEntradas montador = new MontadorEntradas();
    private final List<Evento> eventos = EventosSinteticos.gerar(500, 7);

    @Test
    void mesmaSementeDaMesmoResultado() {
        var a = ValidacaoCruzada.validar(eventos, montador, 5, 42);
        var b = ValidacaoCruzada.validar(eventos, montador, 5, 42);
        assertThat(a.modelo()).isEqualTo(b.modelo());
        assertThat(a.residuosLog()).containsExactly(b.residuosLog());
    }

    @Test
    void cadaEventoTemExatamenteUmaPrevisaoForaDoTreino() {
        var r = ValidacaoCruzada.validar(eventos, montador, 5, 42);
        assertThat(r.residuosLog()).hasSize(eventos.size());
    }

    @Test
    void modeloGanhaDaMedianaQuandoHaRelacaoReal() {
        // Nos dados sintéticos as casas dependem das entradas: o modelo tem que ganhar do chute.
        var r = ValidacaoCruzada.validar(eventos, montador, 5, 42);
        assertThat(r.modelo().r2Log()).isGreaterThan(0.8);
        assertThat(r.modelo().erroRelativoMediano()).isLessThan(r.chuteMediana().erroRelativoMediano());
        assertThat(r.chuteMediana().r2Log()).isLessThan(0.05);
    }

    @Test
    void faixaDe10a90CobreCercaDe80PorCento() {
        var r = ValidacaoCruzada.validar(eventos, montador, 5, 42);
        assertThat(r.coberturaFaixa()).isBetween(0.70, 0.90);
    }

    @Test
    void previsaoPerfeitaTemErroZeroER2Um() {
        double[] realLog = {Math.log1p(10), Math.log1p(100), Math.log1p(1000)};
        MetricasValidacao m = ValidacaoCruzada.metricas(realLog, realLog.clone());
        assertThat(m.erroAbsolutoMedio()).isCloseTo(0, within(1e-9));
        assertThat(m.erroRelativoMediano()).isCloseTo(0, within(1e-9));
        assertThat(m.r2Log()).isCloseTo(1, within(1e-12));
    }

    @Test
    void erroRelativoEmCasas() {
        // Real 100, previsto 150 -> erro relativo 0,5; real 10, previsto 10 -> 0; real 50, previsto 25 -> 0,5.
        double[] real = {Math.log1p(100), Math.log1p(10), Math.log1p(50)};
        double[] prev = {Math.log1p(150), Math.log1p(10), Math.log1p(25)};
        MetricasValidacao m = ValidacaoCruzada.metricas(real, prev);
        assertThat(m.erroRelativoMediano()).isCloseTo(0.5, within(1e-9));
        assertThat(m.erroAbsolutoMediano()).isCloseTo(25, within(1e-9));
    }
}

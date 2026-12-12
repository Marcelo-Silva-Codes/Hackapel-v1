package br.com.hackapel.dados;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Testa a leitura do CSV com um arquivo pequeno e conhecido (src/test/resources). */
class LeitorEventosTest {

    private static final Path EXEMPLO = Path.of("src/test/resources/eventos_exemplo.csv");

    @Test
    void leTodasAsLinhasEConverteOsCampos() {
        List<Evento> eventos = LeitorEventos.ler(EXEMPLO);

        assertThat(eventos).hasSize(3);
        Evento pelotas2015 = eventos.get(0);
        assertThat(pelotas2015.data()).isEqualTo(LocalDate.of(2015, 10, 29));
        assertThat(pelotas2015.municipio()).isEqualTo("Pelotas");
        assertThat(pelotas2015.codIbge()).isEqualTo("4314407");
        assertThat(pelotas2015.tipo()).isEqualTo("chuva_intensa");
        assertThat(pelotas2015.desalojados()).isEqualTo(2623);
        assertThat(pelotas2015.desabrigados()).isEqualTo(257);
        assertThat(pelotas2015.valorHabitacao()).isEqualTo(6083674.28);
    }

    @Test
    void casasSomaDanificadasEDestruidas() {
        Evento comDestruidas = LeitorEventos.ler(EXEMPLO).get(2);
        assertThat(comDestruidas.casas()).isEqualTo(10 + 2);
    }

    @Test
    void trataVirgulaEntreAspasECampoVazio() {
        Evento evento = LeitorEventos.ler(EXEMPLO).get(2);
        assertThat(evento.municipio()).isEqualTo("Cidade, com vírgula");
        assertThat(evento.desalojados()).isZero(); // campo vazio vira 0
    }

    @Test
    void arquivoInexistenteDaMensagemClara() {
        assertThatThrownBy(() -> LeitorEventos.ler(Path.of("nao_existe.csv")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("gerar_csv_eventos.py");
    }
}

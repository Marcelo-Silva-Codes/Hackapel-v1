package br.com.hackapel.dados;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Sobe a aplicação inteira com a base real (dados/eventos_brasil_com_danos.csv)
 * e chama o endpoint como um cliente HTTP faria (MockMvc simula a requisição).
 */
@SpringBootTest
@AutoConfigureMockMvc
class DadosControllerTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void resumoDaBaseReal() throws Exception {
        // Números conferidos na geração do CSV a partir do Atlas.
        mvc.perform(get("/api/dados/resumo"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalEventos").value(15682))
                .andExpect(jsonPath("$.porRegiao.Sul").value(6327))
                .andExpect(jsonPath("$.porRegiao.Sudeste").value(4776))
                .andExpect(jsonPath("$.porTipo.enxurrada").value(3977))
                .andExpect(jsonPath("$.medianaCasas").value(35.0));
    }

    @Test
    void resumoDoArquivoDeExemplo() {
        ResumoDados resumo = DadosController.resumir(
                LeitorEventos.ler(Path.of("src/test/resources/eventos_exemplo.csv")));

        assertThat(resumo.totalEventos()).isEqualTo(3);
        assertThat(resumo.porRegiao()).containsEntry("Sul", 2L).containsEntry("Sudeste", 1L);
        assertThat(resumo.medianaCasas()).isEqualTo(42.0);      // casas: 3975, 42, 12
        assertThat(resumo.maximoCasas()).isEqualTo(3975);
        // A primeira chave do mapa é a região com mais eventos.
        assertThat(resumo.porRegiao().keySet().iterator().next()).isEqualTo("Sul");
    }
}

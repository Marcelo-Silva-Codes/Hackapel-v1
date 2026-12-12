package br.com.hackapel.previsao;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.lessThan;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Testa o endpoint de validação com a base real do Atlas. */
@SpringBootTest
@AutoConfigureMockMvc
class PrevisaoControllerTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void validacaoComABaseReal() throws Exception {
        // Faixas em torno do que já foi medido em Python (R² ≈ 0,33; erro relativo ≈ 81%).
        mvc.perform(get("/api/previsao/validacao"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eventos").value(15682))
                .andExpect(jsonPath("$.partes").value(5))
                // Double.class: pede o número como Double para comparar com 0.28 etc.
                .andExpect(jsonPath("$.modelo.r2Log", allOf(greaterThan(0.28), lessThan(0.38)), Double.class))
                .andExpect(jsonPath("$.modelo.erroRelativoMediano", allOf(greaterThan(0.70), lessThan(0.90)), Double.class))
                .andExpect(jsonPath("$.modeloGanhaDaMediana").value(true))
                .andExpect(jsonPath("$.pesos.length()").value(13))
                .andExpect(jsonPath("$.pesos[0].entrada").value("intercepto"))
                .andExpect(jsonPath("$.pesos[1].entrada").value("log(1+desalojados)"));
    }
}

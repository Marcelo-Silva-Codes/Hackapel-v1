package br.com.hackapel.previsao;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsStringIgnoringCase;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.lessThan;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Testa os endpoints de previsão com a base real do Atlas. */
@SpringBootTest
@AutoConfigureMockMvc
class PrevisaoControllerTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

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
                .andExpect(jsonPath("$.coberturaFaixa", allOf(greaterThan(0.75), lessThan(0.85)), Double.class))
                .andExpect(jsonPath("$.pesos.length()").value(13))
                .andExpect(jsonPath("$.pesos[0].entrada").value("intercepto"))
                .andExpect(jsonPath("$.pesos[1].entrada").value("log(1+desalojados)"));
    }

    @Test
    void respostaDeclaraUtf8() throws Exception {
        var resultado = mvc.perform(get("/api/previsao/validacao"))
                .andExpect(header().string("Content-Type", containsStringIgnoringCase("charset=UTF-8")))
                .andReturn();
        // Lendo os bytes como UTF-8, o acento chega certo.
        String corpo = resultado.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(corpo).contains("prevê");
    }

    @Test
    void previsaoComFaixaMateriaisEParecidos() throws Exception {
        String corpo = mvc.perform(post("/api/previsao")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tipo\":\"vendaval\",\"regiao\":\"Sul\",\"desalojados\":120,\"desabrigados\":30}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode r = json.readTree(corpo);

        long previsto = r.at("/casas/previsto").asLong();
        assertThat(r.at("/casas/minimo").asLong()).isLessThanOrEqualTo(previsto);
        assertThat(r.at("/casas/maximo").asLong()).isGreaterThanOrEqualTo(previsto);
        assertThat(previsto).isPositive();

        // Materiais em ordem alfabética. Telhas de vendaval: taxa do próprio tipo (39 eventos com compras).
        assertThat(r.at("/materiais/0/nome").asText()).isEqualTo("lonas");
        assertThat(r.at("/materiais/1/nome").asText()).isEqualTo("telhas");
        assertThat(r.at("/materiais/1/origemTaxa").asText()).isEqualTo("tipo");
        assertThat(r.at("/materiais/1/eventosTaxa").asInt()).isEqualTo(39);
        double taxaTelhas = r.at("/materiais/1/taxaPorCasa").asDouble();
        assertThat(r.at("/materiais/1/previsto").asLong()).isEqualTo((long) Math.ceil(previsto * taxaTelhas));
        // Lonas de vendaval: só 7 eventos -> usa a taxa geral.
        assertThat(r.at("/materiais/0/origemTaxa").asText()).isEqualTo("geral");
        assertThat(r.at("/avisoTaxas").asText()).contains("compras emergenciais reais");

        // 5 parecidos, todos vendavais (há milhares na base), do mais perto para o mais longe.
        JsonNode parecidos = r.get("eventosParecidos");
        assertThat(parecidos).hasSize(5);
        for (int i = 0; i < 5; i++) {
            assertThat(parecidos.get(i).get("tipo").asText()).isEqualTo("vendaval");
            if (i > 0) {
                assertThat(parecidos.get(i).get("distancia").asDouble())
                        .isGreaterThanOrEqualTo(parecidos.get(i - 1).get("distancia").asDouble());
            }
        }
    }

    @Test
    void aceitaVariacoesDeEscritaDoTipoEDaRegiao() throws Exception {
        mvc.perform(post("/api/previsao")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tipo\":\"Chuva Intensa\",\"regiao\":\"centro-oeste\",\"desalojados\":0,\"desabrigados\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tipo").value("chuva_intensa"))
                .andExpect(jsonPath("$.regiao").value("Centro-oeste"));
    }

    @Test
    void tipoDesconhecidoDa400ComValoresAceitos() throws Exception {
        mvc.perform(post("/api/previsao")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tipo\":\"terremoto\",\"regiao\":\"Sul\",\"desalojados\":1,\"desabrigados\":1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.campo").value("tipo"))
                .andExpect(jsonPath("$.valoresAceitos", hasItem("vendaval")));
    }

    @Test
    void numeroNegativoECampoFaltandoDao400() throws Exception {
        mvc.perform(post("/api/previsao")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tipo\":\"vendaval\",\"regiao\":\"Sul\",\"desalojados\":-5}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.campos.desalojados").value("desalojados não pode ser negativo"))
                .andExpect(jsonPath("$.campos.desabrigados").exists());
    }

    @Test
    void jsonMalformadoDa400() throws Exception {
        mvc.perform(post("/api/previsao")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tipo\":\"vendaval\",\"desalojados\":\"muitos\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").exists());
    }
}

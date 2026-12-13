package br.com.hackapel.enchente;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** POST /api/previsao/antecipada com os dados reais (cenários do mapa e taxas de compras). */
@SpringBootTest
@AutoConfigureMockMvc
class PlanoAntecipadoControllerTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    private JsonNode pedir(String aviso) throws Exception {
        String corpo = mvc.perform(post("/api/previsao/antecipada").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tipo\":\"enchente\",\"data\":\"2026-12-15\",\"avisoInmet\":\"" + aviso + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return json.readTree(corpo);
    }

    private static Map<String, Long> quantidades(JsonNode lista) {
        Map<String, Long> q = new HashMap<>();
        lista.get("materiais").forEach(m -> q.put(m.get("material").asText(), m.get("quantidade").asLong()));
        return q;
    }

    @Test
    void cincoNiveisComAsCasasDosCenarios() throws Exception {
        JsonNode r = pedir("laranja");
        assertThat(r.get("municipio").asText()).isEqualTo("Pelotas");
        assertThat(r.get("nivelMaisProvavel").asInt()).isEqualTo(3);
        JsonNode niveis = r.get("niveis");
        assertThat(niveis).hasSize(5);
        int[] casas = {0, 2480, 5861, 10680, 38166};
        String[] cores = {"verde", "amarelo", "laranja", "vermelho", "roxo"};
        for (int i = 0; i < 5; i++) {
            assertThat(niveis.get(i).get("nivel").asInt()).isEqualTo(i + 1);
            assertThat(niveis.get(i).get("cor").asText()).isEqualTo(cores[i]);
            assertThat(niveis.get(i).get("casas").asInt()).isEqualTo(casas[i]);
        }
    }

    @Test
    void nivelMaisProvavelEOAvisoInformado() throws Exception {
        assertThat(pedir("amarelo").get("nivelMaisProvavel").asInt()).isEqualTo(2);
        assertThat(pedir("ROXO").get("nivelMaisProvavel").asInt()).isEqualTo(5); // aceita maiúsculas
    }

    @Test
    void verdeNaoTemCompras() throws Exception {
        JsonNode verde = pedir("verde").get("niveis").get(0);
        assertThat(verde.get("pessoasEmAbrigos").asLong()).isZero();
        assertThat(verde.at("/abrigo/materiais")).isEmpty();
        assertThat(verde.at("/familiasAtingidas/materiais")).isEmpty();
    }

    @Test
    void vermelhoIgualA2024ReproduzAsComprasDePelotas() throws Exception {
        JsonNode vermelho = pedir("vermelho").get("niveis").get(3);
        assertThat(vermelho.get("pessoasEmAbrigos").asLong()).isEqualTo(683);
        Map<String, Long> abrigo = quantidades(vermelho.get("abrigo"));
        assertThat(abrigo).containsEntry("colchao", 170L).containsEntry("lanche", 1400L)
                .containsEntry("gas_glp_13kg", 100L).containsEntry("esponja", 2000L);
        // Lona saiu da lista de enchente (decisão da equipe).
        assertThat(abrigo).doesNotContainKey("lona");
    }

    @Test
    void familiasUsamAsTaxasDoRSESemCaixaDagua() throws Exception {
        JsonNode laranja = pedir("laranja").get("niveis").get(2);
        Map<String, Long> familias = quantidades(laranja.get("familiasAtingidas"));
        assertThat(familias).containsKeys("cesta_basica", "kit_higiene", "fralda", "kit_limpeza", "cobertor",
                "travesseiro", "lencol", "agua_mineral");
        assertThat(familias).doesNotContainKeys("caixa_dagua", "colchao", "telha");
        laranja.at("/familiasAtingidas/materiais").forEach(m ->
                assertThat(m.get("baseadoEmEventos").asInt()).isGreaterThanOrEqualTo(5));
    }

    @Test
    void quantidadesCrescemComONivel() throws Exception {
        JsonNode niveis = pedir("laranja").get("niveis");
        for (int i = 2; i < 5; i++) {
            long antes = quantidades(niveis.get(i - 1).get("abrigo")).get("colchao");
            long depois = quantidades(niveis.get(i).get("abrigo")).get("colchao");
            assertThat(depois).isGreaterThan(antes);
            long cestasAntes = quantidades(niveis.get(i - 1).get("familiasAtingidas")).get("cesta_basica");
            long cestasDepois = quantidades(niveis.get(i).get("familiasAtingidas")).get("cesta_basica");
            assertThat(cestasDepois).isGreaterThan(cestasAntes);
        }
    }

    @Test
    void quantidadeArredondaParaCima() {
        assertThat(PlanoAntecipadoService.quantidade(5861, new BigDecimal("3.1034"))).isEqualTo(18190);
        assertThat(PlanoAntecipadoService.quantidade(10, new BigDecimal("0.5"))).isEqualTo(5);
        assertThat(PlanoAntecipadoService.quantidade(0, new BigDecimal("3.1"))).isZero();
    }

    @Test
    void avisoOuTipoInvalidoDa400() throws Exception {
        mvc.perform(post("/api/previsao/antecipada").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tipo\":\"enchente\",\"data\":\"2026-12-15\",\"avisoInmet\":\"azul\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.campo").value("avisoInmet"));
        mvc.perform(post("/api/previsao/antecipada").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tipo\":\"vendaval\",\"data\":\"2026-12-15\",\"avisoInmet\":\"laranja\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.campo").value("tipo"));
        mvc.perform(post("/api/previsao/antecipada").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tipo\":\"enchente\",\"avisoInmet\":\"laranja\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.campos.data").exists());
    }
}

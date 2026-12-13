package br.com.hackapel.enchente;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Endpoints do plano de enchente, com os dados reais gerados por scripts/gerar_enchente.py.
 * Os números conferidos são os da apresentação oficial do desafio.
 */
@SpringBootTest
@AutoConfigureMockMvc
class EnchenteControllerTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private DadosEnchente dados;

    private JsonNode getJson(String url) throws Exception {
        String corpo = mvc.perform(get(url)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return json.readTree(corpo);
    }

    @Test
    void conferenciasOficiaisDosCenarios() throws Exception {
        JsonNode lista = getJson("/api/enchente/cenarios");
        Map<String, JsonNode> porId = new java.util.HashMap<>();
        lista.forEach(c -> porId.put(c.get("id").asText(), c));

        assertThat(porId).containsOnlyKeys("cota_0_2_fora_dique", "abaixo_4_fora_dique", "cota_0_2", "igual_2024", "abaixo_4");
        assertThat(porId.get("cota_0_2").get("casas").asInt()).isEqualTo(7410);
        assertThat(porId.get("cota_0_2").get("dentroDique").asInt()).isEqualTo(4930);
        assertThat(porId.get("cota_0_2").get("foraDique").asInt()).isEqualTo(2480);
        assertThat(porId.get("abaixo_4").get("casas").asInt()).isEqualTo(38166);
        assertThat(porId.get("abaixo_4").get("dentroDique").asInt()).isEqualTo(32305);
        assertThat(porId.get("abaixo_4").get("foraDique").asInt()).isEqualTo(5861);
        assertThat(porId.get("abaixo_4_fora_dique").get("casas").asInt()).isEqualTo(5861);
        assertThat(porId.get("cota_0_2_fora_dique").get("casas").asInt()).isEqualTo(2480);
        assertThat(porId.get("igual_2024").get("casas").asInt()).isEqualTo(10680);
    }

    @Test
    void conferenciasOficiaisDosEquipamentos() {
        Map<String, Long> abaixo4 = dados.equipamentos().stream()
                .filter(e -> !"nenhuma".equals(e.faixaCota()))
                .collect(Collectors.groupingBy(DadosEnchente.Equipamento::tipo, Collectors.counting()));
        assertThat(abaixo4.getOrDefault("UBS", 0L)).isEqualTo(7);
        assertThat(abaixo4.getOrDefault("Escola municipal", 0L)).isEqualTo(6);
        assertThat(abaixo4.getOrDefault("Escola particular", 0L)).isEqualTo(1);
        assertThat(abaixo4.getOrDefault("Hospital", 0L)).isZero();
        assertThat(dados.equipamentos().stream().filter(DadosEnchente.Equipamento::alagadoEm2024).count()).isEqualTo(5);
    }

    @Test
    void somaDasMicrorregioesFechaComOTotal() {
        int soma = dados.microrregioes().stream().mapToInt(m -> m.casasPorCenario().get("abaixo_4")).sum();
        assertThat(soma).isEqualTo(38166);
        assertThat(dados.microrregioes().stream().mapToInt(DadosEnchente.Microrregiao::domicilios).sum()).isEqualTo(165896);
    }

    @Test
    void igual2024UsaOsDadosReais() throws Exception {
        JsonNode r = getJson("/api/enchente/cenarios/igual_2024");
        assertThat(r.get("base").asText()).isEqualTo("dados reais");
        assertThat(r.get("fatorEscala").asDouble()).isEqualTo(1.0);
        assertThat(r.at("/pessoas/emAbrigos").asLong()).isEqualTo(683);
        assertThat(r.at("/pessoas/foraDeCasa").asLong()).isEqualTo(2000);
        assertThat(r.at("/pessoas/familiasAtingidas").asLong()).isEqualTo(8000);
        assertThat(r.at("/materiais/0/material").asText()).isEqualTo("Colchão");
        assertThat(r.at("/materiais/0/quantidade").asLong()).isEqualTo(170);
        // Os 5 equipamentos alagados em 2024 (lista oficial).
        assertThat(r.get("equipamentosAtingidos")).hasSize(5);
        assertThat(r.get("fontes").toString()).contains("Decreto Municipal 7.072/2025");
    }

    @Test
    void abaixo4EEstimativaProporcional() throws Exception {
        JsonNode r = getJson("/api/enchente/cenarios/abaixo_4");
        assertThat(r.get("base").asText()).isEqualTo("estimativa proporcional a 2024");
        assertThat(r.at("/casas/total").asInt()).isEqualTo(38166);
        assertThat(r.at("/materiais/0/quantidade").asLong()).isEqualTo(608); // 170 × 38166 ÷ 10680, para cima
        assertThat(r.get("microrregioes")).hasSizeLessThanOrEqualTo(10);
        // Abaixo de 4 m: 7 UBS + 6 municipais + 10 estaduais + 1 particular, 0 hospitais
        assertThat(r.get("equipamentosAtingidos")).hasSize(24);
    }

    @Test
    void abrigosFicamForaDaAreaAbaixoDe4mEOrdenadosPorDistancia() throws Exception {
        Set<String> abaixo4 = dados.equipamentos().stream().filter(e -> !"nenhuma".equals(e.faixaCota()))
                .map(DadosEnchente.Equipamento::nome).collect(Collectors.toSet());
        for (String id : new String[]{"cota_0_2_fora_dique", "abaixo_4_fora_dique", "cota_0_2", "igual_2024", "abaixo_4"}) {
            JsonNode abrigos = getJson("/api/enchente/cenarios/" + id).get("abrigosCandidatos");
            assertThat(abrigos).hasSize(10);
            double anterior = 0;
            for (JsonNode a : abrigos) {
                assertThat(a.get("tipo").asText()).isIn("Escola municipal", "Escola estadual");
                assertThat(abaixo4).doesNotContain(a.get("nome").asText());
                assertThat(a.get("distanciaKm").asDouble()).isGreaterThanOrEqualTo(anterior);
                anterior = a.get("distanciaKm").asDouble();
            }
        }
    }

    @Test
    void cenarioDesconhecidoDa404() throws Exception {
        mvc.perform(get("/api/enchente/cenarios/tsunami"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.cenariosValidos.length()").value(5));
    }

    @Test
    void camadasGeoJson() throws Exception {
        JsonNode g = getJson("/api/enchente/camadas");
        assertThat(g.get("type").asText()).isEqualTo("FeatureCollection");
        Map<String, Long> porCamada = new java.util.HashMap<>();
        g.get("features").forEach(f -> porCamada.merge(f.at("/properties/camada").asText(), 1L, Long::sum));
        // 17 + 77 placemarks de cota, 107 microrregiões, 145 equipamentos (37+37+49+16+6)
        assertThat(porCamada).containsEntry("cota", 94L).containsEntry("microrregiao", 107L)
                .containsEntry("equipamento", 145L);
    }

    @Autowired
    private EnchentePropriedades config;

    @Test
    void textosDaConfiguracaoComAcentoCorreto() {
        // A configuração fica em application.yml (lido em UTF-8). Se fosse .properties (ISO-8859-1),
        // "Colchão" chegaria como "ColchÃ£o".
        assertThat(config.materiais().get(0).material()).isEqualTo("Colchão");
        assertThat(config.fontes().get(1)).startsWith("Áreas baixas");
    }
}

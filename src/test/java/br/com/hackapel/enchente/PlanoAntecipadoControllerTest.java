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

/** POST /api/previsao/antecipada com os dados reais (cenários do mapa, portaria de PE e taxas de compras). */
@SpringBootTest
@AutoConfigureMockMvc
class PlanoAntecipadoControllerTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private PlanoAntecipadoService servico;

    private JsonNode pedir(String aviso) throws Exception {
        return pedirJson("{\"tipo\":\"enchente\",\"data\":\"2026-12-15\",\"avisoInmet\":\"" + aviso + "\"}");
    }

    private JsonNode pedirJson(String corpoPedido) throws Exception {
        String corpo = mvc.perform(post("/api/previsao/antecipada").contentType(MediaType.APPLICATION_JSON)
                        .content(corpoPedido))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return json.readTree(corpo);
    }

    /** Dias de atendimento do application.yml (enchente.familias.dias). */
    private static final int DIAS = 15;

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
    void devolveOsNiveisDeAguaEAChuvaInformados() throws Exception {
        String corpo = mvc.perform(post("/api/previsao/antecipada").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tipo\":\"enchente\",\"data\":\"2026-12-15\",\"avisoInmet\":\"laranja\","
                                + "\"nivelSaoGoncaloM\":2.1,\"nivelLagoaM\":1.8,\"chuvaPrevistaMm\":75}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode r = json.readTree(corpo);
        assertThat(r.get("nivelSaoGoncaloM").asDouble()).isEqualTo(2.1);
        assertThat(r.get("nivelLagoaM").asDouble()).isEqualTo(1.8);
        assertThat(r.get("chuvaPrevistaMm").asDouble()).isEqualTo(75.0);
        assertThat(r.get("nivelMaisProvavel").asInt()).isEqualTo(3); // ainda é o aviso que define o nível
    }

    @Test
    void chuvaNegativaDa400() throws Exception {
        mvc.perform(post("/api/previsao/antecipada").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tipo\":\"enchente\",\"data\":\"2026-12-15\",\"avisoInmet\":\"laranja\",\"chuvaPrevistaMm\":-5}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.campos.chuvaPrevistaMm").exists());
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
        // Itens proporcionais à compra: iguais aos de 2024.
        assertThat(abrigo).containsEntry("gas_glp_13kg", 100L).containsEntry("esponja", 2000L)
                .containsEntry("sabao_em_po", 1000L);
        // Colchão e lanche por pessoa (necessidade): 683 pessoas -> 683 colchões e
        // 683 × 2 lanches × 15 dias = 20.490 lanches no período.
        assertThat(abrigo).containsEntry("colchao", 683L).containsEntry("lanche", 20490L);
        // Lona saiu da lista de enchente (decisão da equipe).
        assertThat(abrigo).doesNotContainKey("lona");
    }

    @Test
    void colchaoELancheAcompanhamAsPessoasNoAbrigo() throws Exception {
        JsonNode niveis = pedir("laranja").get("niveis");
        for (int i = 1; i < 5; i++) {
            long pessoas = niveis.get(i).get("pessoasEmAbrigos").asLong();
            Map<String, Long> abrigo = quantidades(niveis.get(i).get("abrigo"));
            assertThat(abrigo.get("colchao")).isEqualTo(pessoas);       // 1 colchão por pessoa
            assertThat(abrigo.get("lanche")).isEqualTo(2 * pessoas * DIAS); // 2 por pessoa por dia × dias
        }
    }

    @Test
    void familiasDoVermelhoSeguemAPortariaDePE() throws Exception {
        // Vermelho = 2024: 8.000 famílias atingidas e 2.000 pessoas fora de casa.
        JsonNode vermelho = pedir("vermelho").get("niveis").get(3);
        Map<String, Long> f = quantidades(vermelho.get("familiasAtingidas"));
        // 2,48 moradores por domicílio = 1 fração de até 4 pessoas; 15 dias = 1 entrega.
        assertThat(f).containsEntry("cesta_basica", 8000L)
                .containsEntry("kit_higiene", 8000L)
                .containsEntry("agua_mineral", 160000L)   // 20 L por família
                .containsEntry("kit_limpeza", 8000L)      // 1 por residência
                .containsEntry("lencol", 4000L);          // 2 por pessoa fora de casa
        // Cobertor e travesseiro: 1 por pessoa fora de casa (mesma base do lençol).
        assertThat(f).containsEntry("cobertor", 2000L).containsEntry("travesseiro", 2000L);
        // Fralda: 19.840 pessoas × 3,04% = 604 bebês × 6 por dia × 15 dias = 54.360 fraldas ÷ 30 = 1.812 pacotes.
        assertThat(f).containsEntry("fralda", 1812L);
        assertThat(f).doesNotContainKeys("caixa_dagua", "colchao", "telha");
    }

    @Test
    void familiasPelaNecessidadeNaoDependemDeEventos() throws Exception {
        JsonNode laranja = pedir("laranja").get("niveis").get(2);
        // Todos os itens das famílias vêm de norma ou necessidade (nenhum usa a mediana do RS).
        laranja.at("/familiasAtingidas/materiais").forEach(m ->
                assertThat(m.get("baseadoEmEventos").asInt()).isZero());
        // Laranja: 4.391 famílias -> 10.890 pessoas -> 332 bebês × 90 fraldas = 29.880 ÷ 30 = 996 pacotes.
        assertThat(quantidades(laranja.get("familiasAtingidas"))).containsEntry("fralda", 996L);
        // Laranja: 8.000 × 5.861 ÷ 10.680 = 4.390,3 -> 4.391 famílias -> 4.391 cestas.
        assertThat(quantidades(laranja.get("familiasAtingidas"))).containsEntry("cesta_basica", 4391L);
        assertThat(laranja.at("/familiasAtingidas/materiais/1/unidade").asText()).isEqualTo("L"); // água em litros
    }

    @Test
    void reguaDoSaoGoncaloAcimaDoAvisoSobeONivel() throws Exception {
        // 3,10 m passa do pico de 2024 (3,04 m) -> vermelho, mais grave que o laranja informado.
        JsonNode r = pedirJson("{\"tipo\":\"enchente\",\"data\":\"2026-12-15\",\"avisoInmet\":\"laranja\","
                + "\"nivelSaoGoncaloM\":3.10}");
        assertThat(r.get("avisoInmet").asText()).isEqualTo("laranja");
        assertThat(r.get("nivelMaisProvavel").asInt()).isEqualTo(4);
        // A resposta traz só os números: sem "fontes" e sem "descricao" nas listas.
        assertThat(r.has("fontes")).isFalse();
        assertThat(r.at("/niveis/3/abrigo").has("descricao")).isFalse();
    }

    @Test
    void reguaAbaixoDoAvisoNaoBaixaONivel() throws Exception {
        JsonNode r = pedirJson("{\"tipo\":\"enchente\",\"data\":\"2026-12-15\",\"avisoInmet\":\"vermelho\","
                + "\"nivelSaoGoncaloM\":1.50}");
        assertThat(r.get("nivelMaisProvavel").asInt()).isEqualTo(4);
    }

    @Test
    void cortesDaRegua() {
        PlanoAntecipadoService s = servico;
        assertThat(s.nivelPelaRegua(null)).isZero();
        assertThat(s.nivelPelaRegua(2.0)).isEqualTo(1);
        assertThat(s.nivelPelaRegua(2.10)).isEqualTo(2);  // cota de atenção
        assertThat(s.nivelPelaRegua(2.6)).isEqualTo(3);
        assertThat(s.nivelPelaRegua(3.05)).isEqualTo(4);  // acima do pico de 2024
        assertThat(s.nivelPelaRegua(4.0)).isEqualTo(5);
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

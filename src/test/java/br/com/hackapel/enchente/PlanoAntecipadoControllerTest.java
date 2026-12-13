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
        // Vermelho = 2024: 8.000 famílias atingidas (exposição pelo mapa).
        JsonNode r = pedir("vermelho");
        Map<String, Long> f = quantidades(r.get("niveis").get(3).get("familiasAtingidas"));
        // 2,48 moradores por domicílio = 1 fração de até 4 pessoas; 15 dias = 1 entrega.
        assertThat(f).containsEntry("cesta_basica", 8000L)
                .containsEntry("kit_higiene", 8000L)
                .containsEntry("agua_mineral", 160000L);  // 20 L por família
        // Fralda: 19.840 pessoas × 3,04% = 604 bebês × 6 por dia × 15 dias = 54.360 fraldas ÷ 30 = 1.812 pacotes.
        assertThat(f).containsEntry("fralda", 1812L);
        // Reposição pelo DANO previsto pelo XGBoost: 1 kit de limpeza por casa danificada; roupa de cama
        // pelas pessoas dessas casas (2 lençóis, 1 cobertor, 1 travesseiro).
        JsonNode danos = r.at("/previsao/danos");
        long casas = danos.get("casas").asLong(), pessoas = danos.get("pessoas").asLong();
        assertThat(f).containsEntry("kit_limpeza", casas)
                .containsEntry("lencol", 2 * pessoas)
                .containsEntry("cobertor", pessoas)
                .containsEntry("travesseiro", pessoas);
        assertThat(f).doesNotContainKeys("caixa_dagua", "colchao", "telha");
    }

    @Test
    void modeloTreinadoPreveMaisDanosComMaisChuva() throws Exception {
        JsonNode pouca = pedirJson("{\"tipo\":\"enchente\",\"data\":\"2026-05-10\",\"avisoInmet\":\"laranja\",\"chuvaPrevistaMm\":20}")
                .at("/previsao/danos");
        JsonNode muita = pedirJson("{\"tipo\":\"enchente\",\"data\":\"2026-05-10\",\"avisoInmet\":\"laranja\",\"chuvaPrevistaMm\":300}")
                .at("/previsao/danos");
        assertThat(muita.get("casas").asInt()).isGreaterThan(pouca.get("casas").asInt());
        assertThat(muita.get("modelo").asText()).startsWith("XGBoost");
        // Faixa contém o valor central; 3 eventos parecidos para mostrar à banca.
        assertThat(muita.get("casasMin").asInt()).isLessThanOrEqualTo(muita.get("casas").asInt());
        assertThat(muita.get("casasMax").asInt()).isGreaterThanOrEqualTo(muita.get("casas").asInt());
        assertThat(muita.get("eventosParecidos")).hasSize(3);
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

    @Autowired
    private PrevisaoPelaAgua agua;

    private JsonNode previsao(String extras) throws Exception {
        return pedirJson("{\"tipo\":\"enchente\",\"data\":\"2026-12-15\",\"avisoInmet\":\"amarelo\"" + extras + "}")
                .get("previsao");
    }

    @Test
    void casasPeloNivelDaAgua() {
        // Reta entre 2,10 m (0 casas) e o pico de 2024 (10.680 casas); central com a mediana dos picos (3,06 m).
        assertThat(agua.estimar(2.0, null).casas()).isZero();
        assertThat(agua.estimar(3.06, null).casas()).isEqualTo(10680);
        PrevisaoPelaAgua.Estimativa e = agua.estimar(3.06, null);
        assertThat(e.casasMin()).isEqualTo(10253);  // com o pico de 3,10 m
        assertThat(e.casasMax()).isEqualTo(10908);  // com o pico de 3,04 m
        assertThat(agua.estimar(9.0, null).casas()).isEqualTo(38166); // limite do mapa
        // Só a Lagoa: 1,70 m (0) a 2,88 m (10.680). 2,29 m = metade = 5.340.
        assertThat(agua.estimar(null, 2.29)).extracting("base", "casas").containsExactly("lagoa", 5340);
        // As duas: vale a que indica mais casas.
        assertThat(agua.estimar(2.2, 2.29).base()).isEqualTo("lagoa");
        assertThat(agua.estimar(null, null)).isNull();
    }

    @Test
    void chuvaDefineOsDiasDeAtendimento() {
        assertThat(agua.dias(null)).isEqualTo(15);
        assertThat(agua.dias(50.0)).isEqualTo(15);
        assertThat(agua.dias(75.0)).isEqualTo(20);
        assertThat(agua.dias(160.0)).isEqualTo(30);  // 110 mm acima de 50 = 3 blocos de 50
    }

    @Test
    void dadosDiferentesGeramComprasDiferentes() throws Exception {
        JsonNode a = previsao(",\"nivelSaoGoncaloM\":2.6,\"chuvaPrevistaMm\":40");
        JsonNode b = previsao(",\"nivelSaoGoncaloM\":2.8,\"chuvaPrevistaMm\":40");
        JsonNode c = previsao(",\"nivelSaoGoncaloM\":2.8,\"chuvaPrevistaMm\":160");
        assertThat(b.get("casas").asInt()).isGreaterThan(a.get("casas").asInt());
        long cestasA = quantidades(a.get("familiasAtingidas")).get("cesta_basica");
        long cestasB = quantidades(b.get("familiasAtingidas")).get("cesta_basica");
        assertThat(cestasB).isGreaterThan(cestasA);
        // Mesma água, mais chuva: mais dias -> mais lanches e mais cestas (entrega a cada 15 dias).
        assertThat(c.get("diasAtendimento").asInt()).isEqualTo(30);
        assertThat(quantidades(c.get("abrigo")).get("lanche")).isGreaterThan(quantidades(b.get("abrigo")).get("lanche"));
        assertThat(quantidades(c.get("familiasAtingidas")).get("cesta_basica")).isEqualTo(2 * cestasB);
    }

    @Test
    void previsaoNoPicoDe2024ReproduzOVermelho() throws Exception {
        JsonNode p = previsao(",\"nivelSaoGoncaloM\":3.06");
        assertThat(p.get("base").asText()).isEqualTo("sao_goncalo");
        assertThat(p.get("casas").asInt()).isEqualTo(10680);
        assertThat(p.get("pessoasEmAbrigos").asLong()).isEqualTo(683);
        assertThat(p.get("familias").asLong()).isEqualTo(8000);
        assertThat(p.get("pessoasAtingidas").asLong()).isEqualTo(26487); // 10.680 × 2,48, para cima
        assertThat(p.get("nivelEquivalente").asInt()).isEqualTo(4);
        assertThat(quantidades(p.get("familiasAtingidas"))).containsEntry("cesta_basica", 8000L);
    }

    @Test
    void semNivelDeAguaUsaAsCasasDoAviso() throws Exception {
        JsonNode p = previsao("");
        assertThat(p.get("base").asText()).isEqualTo("aviso");
        assertThat(p.get("casas").asInt()).isEqualTo(2480); // amarelo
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

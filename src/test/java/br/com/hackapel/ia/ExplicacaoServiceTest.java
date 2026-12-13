package br.com.hackapel.ia;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Testa o endpoint de explicação. O LlmClient é substituído por um dublê de teste (@MockitoBean),
 * para controlar a resposta da IA sem chamar o Groq.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ExplicacaoServiceTest {

    private static final String PEDIDO =
            "{\"tipo\":\"vendaval\",\"regiao\":\"Sul\",\"desalojados\":120,\"desabrigados\":30}";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private LlmClient llm;

    @Test
    void devolvePrevisaoEExplicacao() throws Exception {
        when(llm.conversar(anyString(), anyString()))
                .thenReturn(new LlmClient.RespostaLlm("Explicação simples.", "modelo-principal"));

        mvc.perform(post("/api/previsao/explicacao").contentType(MediaType.APPLICATION_JSON).content(PEDIDO))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.explicacao").value("Explicação simples."))
                .andExpect(jsonPath("$.modeloUsado").value("modelo-principal"))
                .andExpect(jsonPath("$.numerosForaDoPrompt").isEmpty())
                .andExpect(jsonPath("$.previsao.casas.previsto").isNumber());
    }

    @Test
    void promptLevaOsNumerosDaPrevisaoEAsRegras() throws Exception {
        when(llm.conversar(anyString(), anyString()))
                .thenReturn(new LlmClient.RespostaLlm("ok", "m"));

        mvc.perform(post("/api/previsao/explicacao").contentType(MediaType.APPLICATION_JSON).content(PEDIDO))
                .andExpect(status().isOk());

        ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
        verify(llm).conversar(eq(ExplicacaoService.INSTRUCAO_SISTEMA), prompt.capture());
        assertThat(prompt.getValue())
                .contains("Casas atingidas previstas:")
                .contains("Desalojados: 120")
                .contains("EVENTOS PASSADOS MAIS PARECIDOS")
                .contains("telhas")
                .contains("compras reais");
        assertThat(ExplicacaoService.INSTRUCAO_SISTEMA).contains("SOMENTE números");
    }

    @Test
    void falhaDaIaNaoDerrubaAPrevisao() throws Exception {
        when(llm.conversar(anyString(), anyString())).thenThrow(new LlmException("Modelo principal e reserva falharam"));

        mvc.perform(post("/api/previsao/explicacao").contentType(MediaType.APPLICATION_JSON).content(PEDIDO))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.explicacao").doesNotExist())
                .andExpect(jsonPath("$.erroExplicacao").isString())
                .andExpect(jsonPath("$.previsao.casas.previsto").isNumber())
                .andExpect(jsonPath("$.previsao.materiais.length()").value(2));
    }

    @Test
    void entradaInvalidaContinuaDando400() throws Exception {
        mvc.perform(post("/api/previsao/explicacao").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tipo\":\"terremoto\",\"regiao\":\"Sul\",\"desalojados\":1,\"desabrigados\":1}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void conferenciaAchaNumerosInventados() {
        String prompt = "Casas previstas: 142. Faixa de 23 a 937. Telhas: 5680. Peso 1,20. Data 2007-11-14.";
        // "5.680" e "1,20" estão no prompt (só muda o separador); "300" e "15%" não estão.
        String texto = "Prevemos 142 casas (de 23 a 937), 5.680 telhas, fator 1,20, em 14/11/2007. "
                + "Talvez 300 casas, alta de 15%.";
        assertThat(ExplicacaoService.numerosForaDoPrompt(texto, prompt)).containsExactly("300", "15");
    }
}

package br.com.hackapel.ia;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.net.SocketTimeoutException;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withTooManyRequests;

/**
 * Testa o cliente de IA contra um servidor SIMULADO (MockRestServiceServer): nenhuma chamada
 * sai para a internet. Assim testamos a troca para o modelo reserva sem depender do Groq.
 */
class LlmClientTest {

    private static final String URL = "https://api.teste/v1/chat/completions";
    private static final String RESPOSTA_OK = """
            {"choices":[{"message":{"role":"assistant","content":"  Explicação de teste.  "}}]}
            """;

    private MockRestServiceServer servidor;
    private LlmClient cliente;

    @BeforeEach
    void preparar() {
        cliente = criarCliente("chave-teste");
    }

    private LlmClient criarCliente(String chave) {
        LlmPropriedades props = new LlmPropriedades("https://api.teste/v1", chave,
                "modelo-principal", "modelo-reserva", Duration.ofSeconds(1), Duration.ofSeconds(1), "low");
        RestClient.Builder builder = RestClient.builder();
        // Liga o servidor simulado ao builder ANTES de o cliente construir o RestClient.
        servidor = MockRestServiceServer.bindTo(builder).build();
        return new LlmClient(props, builder);
    }

    @Test
    void sucessoComOModeloPrincipal() {
        servidor.expect(requestTo(URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer chave-teste"))
                .andExpect(jsonPath("$.model").value("modelo-principal"))
                .andExpect(jsonPath("$.messages[0].role").value("system"))
                .andExpect(jsonPath("$.messages[1].content").value("pergunta"))
                .andExpect(jsonPath("$.reasoning_effort").value("low"))
                .andRespond(withSuccess(RESPOSTA_OK, MediaType.APPLICATION_JSON));

        LlmClient.RespostaLlm r = cliente.conversar("instrução", "pergunta");

        assertThat(r.texto()).isEqualTo("Explicação de teste.");
        assertThat(r.modeloUsado()).isEqualTo("modelo-principal");
        servidor.verify();
    }

    @Test
    void trocaParaOReservaEm429() {
        servidor.expect(jsonPath("$.model").value("modelo-principal")).andRespond(withTooManyRequests());
        servidor.expect(jsonPath("$.model").value("modelo-reserva"))
                .andRespond(withSuccess(RESPOSTA_OK, MediaType.APPLICATION_JSON));

        assertThat(cliente.conversar("i", "p").modeloUsado()).isEqualTo("modelo-reserva");
        servidor.verify();
    }

    @Test
    void trocaParaOReservaEmErro5xx() {
        servidor.expect(jsonPath("$.model").value("modelo-principal")).andRespond(withServerError());
        servidor.expect(jsonPath("$.model").value("modelo-reserva"))
                .andRespond(withSuccess(RESPOSTA_OK, MediaType.APPLICATION_JSON));

        assertThat(cliente.conversar("i", "p").modeloUsado()).isEqualTo("modelo-reserva");
    }

    @Test
    void trocaParaOReservaEmTempoEsgotado() {
        servidor.expect(jsonPath("$.model").value("modelo-principal"))
                .andRespond(withException(new SocketTimeoutException("Read timed out")));
        servidor.expect(jsonPath("$.model").value("modelo-reserva"))
                .andRespond(withSuccess(RESPOSTA_OK, MediaType.APPLICATION_JSON));

        assertThat(cliente.conversar("i", "p").modeloUsado()).isEqualTo("modelo-reserva");
    }

    @Test
    void falhaQuandoOsDoisModelosFalham() {
        servidor.expect(jsonPath("$.model").value("modelo-principal")).andRespond(withServerError());
        servidor.expect(jsonPath("$.model").value("modelo-reserva")).andRespond(withServerError());

        assertThatThrownBy(() -> cliente.conversar("i", "p"))
                .isInstanceOf(LlmException.class)
                .hasMessageContaining("reserva");
    }

    @Test
    void chaveInvalidaNaoTrocaDeModelo() {
        // 401: o reserva falharia do mesmo jeito; só uma chamada deve acontecer.
        servidor.expect(jsonPath("$.model").value("modelo-principal")).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThatThrownBy(() -> cliente.conversar("i", "p")).isInstanceOf(LlmException.class);
        servidor.verify();
    }

    @Test
    void semChaveNemChamaOServidor() {
        LlmClient semChave = criarCliente("");
        assertThatThrownBy(() -> semChave.conversar("i", "p"))
                .isInstanceOf(LlmException.class)
                .hasMessageContaining("LLM_API_KEY");
        servidor.verify(); // nenhuma requisição esperada, nenhuma feita
    }

    @Test
    void aceitaRespostaSemContentTypeJson() {
        // Já aconteceu numa chamada real: a resposta chegou como application/octet-stream.
        servidor.expect(requestTo(URL)).andRespond(withSuccess(RESPOSTA_OK, MediaType.APPLICATION_OCTET_STREAM));
        assertThat(cliente.conversar("i", "p").texto()).isEqualTo("Explicação de teste.");
    }

    @Test
    void respostaVaziaTentaOReserva() {
        String vazia = "{\"choices\":[{\"message\":{\"content\":\"\"},\"finish_reason\":\"length\"}]}";
        servidor.expect(jsonPath("$.model").value("modelo-principal"))
                .andRespond(withSuccess(vazia, MediaType.APPLICATION_JSON));
        servidor.expect(jsonPath("$.model").value("modelo-reserva"))
                .andRespond(withSuccess(RESPOSTA_OK, MediaType.APPLICATION_JSON));

        assertThat(cliente.conversar("i", "p").modeloUsado()).isEqualTo("modelo-reserva");
    }

    @Test
    void duasRespostasVaziasFalhamComOMotivo() {
        String vazia = "{\"choices\":[{\"message\":{\"content\":\"\"},\"finish_reason\":\"length\"}]}";
        servidor.expect(requestTo(URL)).andRespond(withSuccess(vazia, MediaType.APPLICATION_JSON));
        servidor.expect(requestTo(URL)).andRespond(withSuccess(vazia, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> cliente.conversar("i", "p"))
                .isInstanceOf(LlmException.class)
                .hasMessageContaining("vazia")
                .hasMessageContaining("length");
    }
}

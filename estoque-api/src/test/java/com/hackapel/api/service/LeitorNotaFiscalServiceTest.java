package com.hackapel.api.service;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Leitura de nota fiscal sem rede: mapeamento de nomes, XML da NF-e e resposta da IA. */
class LeitorNotaFiscalServiceTest {

    // Sem chave: nenhum teste aqui chama o Groq.
    private final LeitorNotaFiscalService leitor =
            new LeitorNotaFiscalService("http://localhost:1", "", "openai/gpt-oss-120b", "modelo-imagem");

    @Test
    void ligaONomeDaNotaAoCodigoDaPrevisao() {
        assertThat(MapeadorMateriais.nomeNoEstoque("Cesta Básica 25kg Alimentos")).isEqualTo("CESTA_BASICA");
        assertThat(MapeadorMateriais.nomeNoEstoque("LENÇOL P/ COLCHÃO SOLTEIRO")).isEqualTo("LENCOL");
        assertThat(MapeadorMateriais.nomeNoEstoque("ÁGUA SANITÁRIA 2L")).isEqualTo("AGUA_SANITARIA_2L");
        assertThat(MapeadorMateriais.nomeNoEstoque("AGUA MINERAL S/GAS 500ML")).isEqualTo("AGUA_MINERAL");
        assertThat(MapeadorMateriais.nomeNoEstoque("Kit de Higiene Pessoal")).isEqualTo("KIT_HIGIENE");
        assertThat(MapeadorMateriais.nomeNoEstoque("GÁS GLP P13")).isEqualTo("GAS_GLP_13KG");
        assertThat(MapeadorMateriais.nomeNoEstoque("CESTA_BASICA")).isEqualTo("CESTA_BASICA");
        // Sem correspondência: fica o nome da nota, para o gestor revisar.
        assertThat(MapeadorMateriais.nomeNoEstoque("Lona preta 150 micras")).isEqualTo("LONA PRETA 150 MICRAS");
    }

    @Test
    void quantidadeNoFormatoDoXmlEDoDanfe() {
        assertThat(LeitorNotaFiscalService.inteiro("10.0000")).isEqualTo(10);
        assertThat(LeitorNotaFiscalService.inteiro("1.234,00")).isEqualTo(1234);
        assertThat(LeitorNotaFiscalService.inteiro("2,5")).isEqualTo(3); // fração: para cima
        assertThat(LeitorNotaFiscalService.inteiro("abc")).isZero();
    }

    @Test
    void leOXmlDaNfeSemIa() throws Exception {
        String xml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <nfeProc xmlns="http://www.portalfiscal.inf.br/nfe"><NFe><infNFe>
                  <det nItem="1"><prod><xProd>CESTA BASICA 25KG</xProd><uCom>UN</uCom><qCom>150.0000</qCom></prod></det>
                  <det nItem="2"><prod><xProd>COBERTOR CASAL</xProd><uCom>un</uCom><qCom>40.0000</qCom></prod></det>
                </infNFe></NFe></nfeProc>
                """;
        LeitorNotaFiscalService.Leitura l = leitor.ler("nota.xml", "text/xml", xml.getBytes(StandardCharsets.UTF_8));
        assertThat(l.automatico()).isTrue();
        assertThat(l.itens()).containsExactly(
                new LeitorNotaFiscalService.ItemLido("CESTA_BASICA", "UN", 150, "CESTA BASICA 25KG"),
                new LeitorNotaFiscalService.ItemLido("COBERTOR", "UN", 40, "COBERTOR CASAL"));
    }

    @Test
    void xmlComDoctypeERecusado() {
        // Proteção contra XXE: XML com DOCTYPE não é processado.
        String xml = "<?xml version=\"1.0\"?><!DOCTYPE x [<!ENTITY e SYSTEM \"file:///c:/windows/win.ini\">]><x>&e;</x>";
        LeitorNotaFiscalService.Leitura l = leitor.ler("nota.xml", "text/xml", xml.getBytes(StandardCharsets.UTF_8));
        assertThat(l.automatico()).isFalse();
        assertThat(l.itens()).isEmpty();
    }

    @Test
    void semChaveAFotoVoltaParaPreenchimentoManual() {
        byte[] png = java.util.Base64.getDecoder().decode(
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==");
        LeitorNotaFiscalService.Leitura l = leitor.ler("foto.png", "image/png", png);
        assertThat(l.automatico()).isFalse();
        assertThat(l.observacao()).contains("LLM_API_KEY");
    }

    @Test
    void leOsItensDaRespostaDaIa() {
        String conteudo = "Aqui está: {\\\"itens\\\":[{\\\"nome\\\":\\\"Fralda infantil G\\\",\\\"codigo\\\":\\\"FRALDA\\\","
                + "\\\"quantidade\\\":\\\"30\\\",\\\"unidade\\\":\\\"pct\\\"},{\\\"nome\\\":\\\"Lona\\\",\\\"codigo\\\":null,"
                + "\\\"quantidade\\\":2,\\\"unidade\\\":\\\"RL\\\"}]}";
        String resposta = "{\"choices\":[{\"message\":{\"content\":\"" + conteudo + "\"}}]}";
        List<LeitorNotaFiscalService.ItemLido> itens = leitor.itensDaResposta(resposta);
        assertThat(itens).containsExactly(
                new LeitorNotaFiscalService.ItemLido("FRALDA", "PCT", 30, "Fralda infantil G"),
                new LeitorNotaFiscalService.ItemLido("LONA", "RL", 2, "Lona"));
    }

    @Test
    void litrosPorUnidadeLidosDaDescricao() {
        assertThat(ConversorUnidades.litrosPorUnidade("AGUA MINERAL SEM GAS 5L")).contains(new java.math.BigDecimal("5"));
        assertThat(ConversorUnidades.litrosPorUnidade("Água mineral fardo c/ 12 x 500ml"))
                .hasValueSatisfying(l -> assertThat(l).isEqualByComparingTo("6"));
        assertThat(ConversorUnidades.litrosPorUnidade("CESTA BASICA")).isEmpty();
    }

    @Test
    void siglasDiferentesDaMesmaUnidade() {
        assertThat(ConversorUnidades.mesmaUnidade("PCT", "PAC")).isTrue();
        assertThat(ConversorUnidades.mesmaUnidade("unidade", "UN")).isTrue();
        assertThat(ConversorUnidades.mesmaUnidade("CX", "UN")).isFalse();
    }
}

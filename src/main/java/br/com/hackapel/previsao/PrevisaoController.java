package br.com.hackapel.previsao;

import br.com.hackapel.ia.ExplicacaoService;
import br.com.hackapel.ia.RespostaExplicacao;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Endpoints do modelo de previsão. */
@RestController
@RequestMapping("/api/previsao")
public class PrevisaoController {

    private final ModeloPrevisao modelo;
    private final ServicoPrevisao servico;
    private final ExplicacaoService explicacao;
    private final TaxasCompras taxas;

    public PrevisaoController(ModeloPrevisao modelo, ServicoPrevisao servico, ExplicacaoService explicacao,
                              TaxasCompras taxas) {
        this.modelo = modelo;
        this.servico = servico;
        this.explicacao = explicacao;
        this.taxas = taxas;
    }

    /** GET /api/previsao/taxas: a tabela de taxas de material por casa e de onde cada uma veio. */
    @GetMapping("/taxas")
    public java.util.List<TaxasCompras.Taxa> taxas() {
        return taxas.tabela();
    }

    /**
     * POST /api/previsao/explicacao: a mesma previsão, mais uma explicação escrita pela IA.
     * Se a IA falhar, a resposta continua 200 com a previsão e "explicacao": null.
     */
    @PostMapping("/explicacao")
    public RespostaExplicacao explicar(@Valid @RequestBody PedidoPrevisao pedido) {
        return explicacao.explicar(pedido);
    }

    /**
     * POST /api/previsao: casas e materiais previstos para um evento novo.
     * @Valid faz o Spring aplicar as regras do PedidoPrevisao antes de chegar aqui.
     */
    @PostMapping
    public RespostaPrevisao prever(@Valid @RequestBody PedidoPrevisao pedido) {
        return servico.prever(pedido);
    }

    /** GET /api/previsao/validacao: quão bem o modelo acerta e o que ele aprendeu. */
    @GetMapping("/validacao")
    public RespostaValidacao validacao() {
        ValidacaoCruzada.Resultado v = modelo.validacao();
        return new RespostaValidacao(
                modelo.eventos().size(),
                v.partes(),
                v.semente(),
                v.modelo(),
                v.chuteMediana(),
                v.modelo().erroRelativoMediano() < v.chuteMediana().erroRelativoMediano(),
                v.coberturaFaixa(),
                modelo.quantil10Log(),
                modelo.quantil90Log(),
                Peso.listar(modelo.modelo(), modelo.montador()));
    }
}

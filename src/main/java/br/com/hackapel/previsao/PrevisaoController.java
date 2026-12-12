package br.com.hackapel.previsao;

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

    public PrevisaoController(ModeloPrevisao modelo, ServicoPrevisao servico) {
        this.modelo = modelo;
        this.servico = servico;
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

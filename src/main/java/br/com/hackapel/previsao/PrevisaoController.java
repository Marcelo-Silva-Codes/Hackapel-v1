package br.com.hackapel.previsao;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Endpoints do modelo de previsão. */
@RestController
@RequestMapping("/api/previsao")
public class PrevisaoController {

    private final ModeloPrevisao modelo;

    public PrevisaoController(ModeloPrevisao modelo) {
        this.modelo = modelo;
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
                Peso.listar(modelo.modelo(), modelo.montador()));
    }
}

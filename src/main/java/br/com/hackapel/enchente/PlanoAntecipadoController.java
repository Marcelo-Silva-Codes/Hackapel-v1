package br.com.hackapel.enchente;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Lista de compras antecipada por nível de severidade (enchente em Pelotas). */
@RestController
public class PlanoAntecipadoController {

    private final PlanoAntecipadoService servico;

    public PlanoAntecipadoController(PlanoAntecipadoService servico) {
        this.servico = servico;
    }

    /**
     * POST /api/previsao/antecipada
     * Corpo: {"tipo":"enchente","data":"2026-12-15","avisoInmet":"laranja"}
     */
    @PostMapping("/api/previsao/antecipada")
    public RespostaAntecipada planejar(@Valid @RequestBody PedidoAntecipado pedido) {
        return servico.planejar(pedido);
    }
}

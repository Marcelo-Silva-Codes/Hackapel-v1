package br.com.hackapel.enchente;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Plano de resposta a enchente em Pelotas. */
@RestController
@RequestMapping("/api/enchente")
public class EnchenteController {

    private final ServicoEnchente servico;
    private final DadosEnchente dados;

    public EnchenteController(ServicoEnchente servico, DadosEnchente dados) {
        this.servico = servico;
        this.dados = dados;
    }

    /** GET /api/enchente/cenarios: os 5 cenários, com as casas atingidas. */
    @GetMapping("/cenarios")
    public List<RespostaCenario.Resumo> cenarios() {
        return servico.listar();
    }

    /** GET /api/enchente/cenarios/{id}: o plano completo de um cenário. */
    @GetMapping("/cenarios/{id}")
    public RespostaCenario cenario(@PathVariable String id) {
        return servico.detalhar(id);
    }

    /**
     * GET /api/enchente/camadas: GeoJSON para o mapa do front-end.
     * Cada feature tem a propriedade "camada": "cota" (faixaCota, local), "microrregiao"
     * (nome, domicilios, casas_<cenario>) ou "equipamento" (tipo, nome, faixaCota, alagadoEm2024).
     */
    @GetMapping(value = "/camadas", produces = MediaType.APPLICATION_JSON_VALUE)
    public String camadas() {
        return dados.camadas();
    }
}

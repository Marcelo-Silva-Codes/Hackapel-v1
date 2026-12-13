package br.com.hackapel.previsao;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Junta tudo numa previsão: valida o pedido, aplica o modelo, calcula a faixa,
 * converte em materiais e busca os eventos parecidos.
 */
@Service
public class ServicoPrevisao {

    /** Quantos eventos parecidos mostrar. */
    static final int QUANTIDADE_PARECIDOS = 5;

    private final ModeloPrevisao modelo;
    private final BuscadorEventosParecidos buscador;
    private final TaxasCompras taxas;

    public ServicoPrevisao(ModeloPrevisao modelo, BuscadorEventosParecidos buscador, TaxasCompras taxas) {
        this.modelo = modelo;
        this.buscador = buscador;
        this.taxas = taxas;
    }

    public RespostaPrevisao prever(PedidoPrevisao pedido) {
        // Tipo e região: aceitamos variações ("Chuva Intensa", "centro-oeste"), mas só valores conhecidos.
        // Um tipo desconhecido não tem peso no modelo, então não dá para prever: erro 400.
        String tipo = MontadorEntradas.tipoCanonico(pedido.tipo())
                .orElseThrow(() -> new PedidoInvalidoException("tipo",
                        "Tipo de evento desconhecido: '" + pedido.tipo() + "'.", MontadorEntradas.TIPOS));
        String regiao = MontadorEntradas.regiaoCanonica(pedido.regiao())
                .orElseThrow(() -> new PedidoInvalidoException("regiao",
                        "Região desconhecida: '" + pedido.regiao() + "'.", MontadorEntradas.REGIOES));

        double[] entradas = modelo.montador().vetor(tipo, regiao, pedido.desalojados(), pedido.desabrigados());
        Faixa casas = modelo.prever(entradas);

        // Cada material usa a taxa do tipo do evento (ou a geral, se o tipo tem poucas compras).
        List<Material> materiais = new ArrayList<>();
        for (String material : taxas.materiais()) {
            materiais.add(Material.de(taxas.taxa(material, tipo), casas));
        }

        double cobertura = modelo.validacao().coberturaFaixa();
        String comoLer = String.format(Locale.of("pt", "BR"),
                "A previsão é de %d casas. A faixa de %d a %d casas é onde ficaram os valores reais em cerca de %.0f%% "
                        + "dos eventos passados testados (de 10%% a 90%% dos erros do modelo). A faixa é larga porque "
                        + "desalojados, desabrigados, tipo e região explicam só parte das casas atingidas.",
                casas.previsto(), casas.minimo(), casas.maximo(), 100 * cobertura);

        return new RespostaPrevisao(tipo, regiao, pedido.desalojados(), pedido.desabrigados(),
                casas, cobertura, comoLer, materiais, TaxasCompras.AVISO,
                buscador.buscar(tipo, entradas, QUANTIDADE_PARECIDOS));
    }
}

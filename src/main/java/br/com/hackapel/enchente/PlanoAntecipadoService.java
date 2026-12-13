package br.com.hackapel.enchente;

import br.com.hackapel.previsao.PedidoInvalidoException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Lista de compras ANTECIPADA para enchente em Pelotas, por nível de severidade.
 *
 * O gestor informa o nível previsto (ex.: laranja). O sistema devolve os 5 níveis; o informado é o
 * "nivelMaisProvavel". Cada nível corresponde a um cenário do mapa de cotas, que dá o número EXATO
 * de casas na área alagada. Com as casas, duas listas:
 *
 *   abrigo            = compras de Pelotas em 2024 × (casas do nível ÷ 10.680 casas de 2024);
 *                       colchão e lanche = pessoas no abrigo × necessidade por pessoa (1 e 2/dia).
 *   familiasAtingidas = casas do nível × taxa por casa (mediana das prefeituras do RS em enchentes).
 *
 * Tudo arredondado para cima: na dúvida, sobra, não falta.
 */
@Service
public class PlanoAntecipadoService {

    static final String MUNICIPIO = "Pelotas";
    static final String TIPO = "enchente";
    static final Set<String> TIPOS_ACEITOS = Set.of("enchente", "inundacao", "inundação");

    static final String DESCRICAO_ABRIGO = "Para montar os abrigos. Base: compras da Prefeitura de Pelotas "
            + "na enchente de 2024, proporcionais às casas atingidas.";
    static final String DESCRICAO_FAMILIAS = "Para distribuir às famílias das casas atingidas. Base: mediana do "
            + "que as prefeituras do RS compraram por casa atingida em enchentes.";

    private final EnchentePropriedades config;
    private final TaxasEnchente taxas;
    private final Map<String, DadosEnchente.Cenario> cenarios;

    public PlanoAntecipadoService(EnchentePropriedades config, TaxasEnchente taxas, DadosEnchente dados) {
        this.config = config;
        this.taxas = taxas;
        this.cenarios = dados.cenarios().stream()
                .collect(Collectors.toMap(DadosEnchente.Cenario::id, Function.identity()));
    }

    public RespostaAntecipada planejar(PedidoAntecipado pedido) {
        if (!TIPOS_ACEITOS.contains(pedido.tipo().trim().toLowerCase(Locale.ROOT))) {
            throw new PedidoInvalidoException("tipo", "Por enquanto o plano antecipado é só para enchente.",
                    List.of(TIPO));
        }
        String aviso = pedido.avisoInmet().trim().toLowerCase(Locale.ROOT);
        EnchentePropriedades.Nivel escolhido = config.niveis().stream()
                .filter(n -> n.cor().equals(aviso)).findFirst()
                .orElseThrow(() -> new PedidoInvalidoException("avisoInmet", "Aviso desconhecido: '"
                        + pedido.avisoInmet() + "'.", config.niveis().stream().map(EnchentePropriedades.Nivel::cor).toList()));

        List<RespostaAntecipada.Nivel> niveis = config.niveis().stream().map(this::montarNivel).toList();
        // Os níveis de água e a chuva são registrados e devolvidos; por enquanto quem define o nível é o aviso.
        return new RespostaAntecipada(MUNICIPIO, TIPO, pedido.data(), aviso, pedido.nivelSaoGoncaloM(),
                pedido.nivelLagoaM(), pedido.chuvaPrevistaMm(), escolhido.nivel(), niveis, config.fontesAntecipada());
    }

    RespostaAntecipada.Nivel montarNivel(EnchentePropriedades.Nivel n) {
        DadosEnchente.Cenario cenario = n.cenario() == null || n.cenario().isBlank() ? null : cenarios.get(n.cenario());
        if (n.cenario() != null && !n.cenario().isBlank() && cenario == null) {
            throw new IllegalStateException("Nível " + n.nivel() + " aponta para um cenário que não existe: " + n.cenario());
        }
        int casas = cenario == null ? 0 : cenario.casas();
        int casasReferencia = config.referencia().casas();

        long pessoas = ServicoEnchente.escalar(config.referencia().pessoasEmAbrigos(), casas, casasReferencia);

        // Abrigo: compras de Pelotas em 2024, proporcionais às casas (mesma conta do plano de cenários).
        // Exceção: itens com "porPessoa" (colchão, lanche) usam a NECESSIDADE = pessoas × porPessoa,
        // porque em 2024 a compra cobriu só parte (o resto veio de doações e do Estado).
        List<RespostaAntecipada.Material> abrigo = new ArrayList<>();
        for (EnchentePropriedades.MaterialReferencia m : config.materiais()) {
            if (m.codigo() == null || m.codigo().isBlank()) {
                continue; // sem código = fora da lista antecipada (ex.: lona)
            }
            long q = m.porPessoa() != null
                    ? pessoas * m.porPessoa()
                    : ServicoEnchente.escalar(m.quantidade(), casas, casasReferencia);
            if (q > 0) {
                abrigo.add(new RespostaAntecipada.Material(m.categoriaCodigo(), m.codigo(), q, m.unidade(), 1));
            }
        }

        // Famílias: casas × taxa por casa das prefeituras do RS.
        List<RespostaAntecipada.Material> familias = new ArrayList<>();
        for (TaxasEnchente.Taxa t : taxas.taxas()) {
            long q = quantidade(casas, t.porCasa());
            if (q > 0) {
                familias.add(new RespostaAntecipada.Material(t.categoria(), t.material(), q, t.unidade(), t.eventos()));
            }
        }

        return new RespostaAntecipada.Nivel(n.nivel(), n.cor(), n.nome(), cenario == null ? null : cenario.nome(), casas,
                pessoas,
                new RespostaAntecipada.Lista(DESCRICAO_ABRIGO, abrigo.isEmpty() ? 0 : 1, abrigo),
                new RespostaAntecipada.Lista(DESCRICAO_FAMILIAS,
                        familias.stream().mapToInt(RespostaAntecipada.Material::baseadoEmEventos).max().orElse(0),
                        familias));
    }

    /** casas × taxa, arredondado para cima, com conta exata (BigDecimal). */
    static long quantidade(int casas, BigDecimal porCasa) {
        return BigDecimal.valueOf(casas).multiply(porCasa).setScale(0, RoundingMode.CEILING).longValueExact();
    }
}

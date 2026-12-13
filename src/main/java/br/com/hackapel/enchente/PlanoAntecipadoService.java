package br.com.hackapel.enchente;

import br.com.hackapel.previsao.PedidoInvalidoException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
 * "nivelMaisProvavel" (ou um mais grave, se a régua do São Gonçalo informada indicar isso). Cada
 * nível corresponde a um cenário do mapa de cotas, que dá o número EXATO de casas na área alagada.
 * Com as casas, duas listas:
 *
 *   abrigo            = compras de Pelotas em 2024 × (casas do nível ÷ 10.680 casas de 2024);
 *                       colchão = 1 por pessoa no abrigo; lanche = 2 por pessoa por dia × dias.
 *   familiasAtingidas = famílias atingidas (8.000 em 2024, proporcionais às casas) × regra da
 *                       Portaria SDS-PE 2976/2025; cobertor e travesseiro = 1 por pessoa fora de
 *                       casa; fralda = bebês de 0 a 2 anos × 6 por dia × dias, em pacotes.
 *
 * Tudo arredondado para cima: na dúvida, sobra, não falta.
 */
@Service
public class PlanoAntecipadoService {

    static final String MUNICIPIO = "Pelotas";
    static final String TIPO = "enchente";
    static final Set<String> TIPOS_ACEITOS = Set.of("enchente", "inundacao", "inundação");

    // Regras dos itens das famílias (application.yml, enchente.familias.itens).
    static final String REGRA_POR_FAMILIA = "por-familia";
    static final String REGRA_POR_RESIDENCIA = "por-residencia";
    static final String REGRA_POR_PESSOA_FORA = "por-pessoa-fora-de-casa";
    static final String REGRA_POR_BEBE = "por-bebe";
    static final String REGRA_TAXA_RS = "taxa-rs";

    /** A portaria conta "1 para cada fração de até 4 pessoas por família". */
    static final BigDecimal PESSOAS_POR_FRACAO = BigDecimal.valueOf(4);

    private static final Locale PT_BR = Locale.forLanguageTag("pt-BR");
    private static final Logger log = LoggerFactory.getLogger(PlanoAntecipadoService.class);

    private final EnchentePropriedades config;
    private final Map<String, TaxasEnchente.Taxa> taxas;
    private final Map<String, DadosEnchente.Cenario> cenarios;

    public PlanoAntecipadoService(EnchentePropriedades config, TaxasEnchente taxas, DadosEnchente dados) {
        this.config = config;
        this.taxas = taxas.taxas().stream()
                .collect(Collectors.toMap(TaxasEnchente.Taxa::material, Function.identity()));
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

        // O aviso do INMET mede chuva; em Pelotas quem alaga é a água do São Gonçalo e da Lagoa. Se a
        // régua informada indicar um nível MAIS GRAVE que o aviso, a lista principal sobe para ele
        // (na dúvida, sobra). Nunca desce: o gestor pode ter motivo para marcar um aviso mais alto.
        int pelaRegua = nivelPelaRegua(pedido.nivelSaoGoncaloM());
        int maisProvavel = Math.max(escolhido.nivel(), pelaRegua);
        if (pelaRegua > escolhido.nivel()) {
            // A resposta só traz o número; o motivo fica no log do servidor, para conferência.
            log.info(String.format(PT_BR, "São Gonçalo a %.2f m indica o nível %d, mais grave que o aviso %s: "
                    + "nivelMaisProvavel elevado para %d.", pedido.nivelSaoGoncaloM(), pelaRegua, aviso, pelaRegua));
        }
        // Lagoa e chuva continuam só registradas: ainda não há corte oficial que ligue esses números às casas.
        return new RespostaAntecipada(MUNICIPIO, TIPO, pedido.data(), aviso, pedido.nivelSaoGoncaloM(),
                pedido.nivelLagoaM(), pedido.chuvaPrevistaMm(), maisProvavel, niveis);
    }

    /**
     * Nível (1 a 5) indicado pela régua do São Gonçalo: começa em 1 e sobe um a cada corte atingido.
     * 0 = régua não informada (não influencia).
     */
    int nivelPelaRegua(Double metros) {
        if (metros == null) {
            return 0;
        }
        BigDecimal m = BigDecimal.valueOf(metros);
        long atingidos = config.reguaSaoGoncalo().cortes().stream().filter(c -> m.compareTo(c) >= 0).count();
        return (int) Math.min(1 + atingidos, config.niveis().size());
    }

    RespostaAntecipada.Nivel montarNivel(EnchentePropriedades.Nivel n) {
        DadosEnchente.Cenario cenario = n.cenario() == null || n.cenario().isBlank() ? null : cenarios.get(n.cenario());
        if (n.cenario() != null && !n.cenario().isBlank() && cenario == null) {
            throw new IllegalStateException("Nível " + n.nivel() + " aponta para um cenário que não existe: " + n.cenario());
        }
        int casas = cenario == null ? 0 : cenario.casas();
        EnchentePropriedades.Referencia ref = config.referencia();
        EnchentePropriedades.Familias fam = config.familias();

        // Pessoas e famílias do nível: números reais de 2024, proporcionais às casas (para cima).
        long pessoasAbrigo = ServicoEnchente.escalar(ref.pessoasEmAbrigos(), casas, ref.casas());
        long familias = ServicoEnchente.escalar(ref.familiasAtingidas(), casas, ref.casas());
        long foraDeCasa = ServicoEnchente.escalar(ref.pessoasForaDeCasa(), casas, ref.casas());

        // Duração: com 15 dias e entrega a cada 15 dias = 1 entrega; com 30 dias seriam 2.
        int dias = fam.dias();
        long entregas = Math.ceilDiv(dias, fam.intervaloEntregaDias());
        // Frações de até 4 pessoas por família: com 2,48 moradores por domicílio, 1 fração.
        long fracoes = fam.moradoresPorDomicilio().divide(PESSOAS_POR_FRACAO, 0, RoundingMode.CEILING).longValueExact();

        // Abrigo: compras de Pelotas em 2024, proporcionais às casas (mesma conta do plano de cenários).
        // Exceção: itens com "porPessoa" (colchão, lanche) usam a NECESSIDADE = pessoas × porPessoa
        // (× dias, no lanche), porque em 2024 a compra cobriu só parte (o resto veio de doações e do Estado).
        List<RespostaAntecipada.Material> abrigo = new ArrayList<>();
        for (EnchentePropriedades.MaterialReferencia m : config.materiais()) {
            if (m.codigo() == null || m.codigo().isBlank()) {
                continue; // sem código = fora da lista antecipada (ex.: lona)
            }
            long q = m.porPessoa() != null
                    ? pessoasAbrigo * m.porPessoa() * (m.multiplicaPorDia() ? dias : 1)
                    : ServicoEnchente.escalar(m.quantidade(), casas, ref.casas());
            if (q > 0) {
                abrigo.add(new RespostaAntecipada.Material(m.categoriaCodigo(), m.codigo(), q, m.unidade(), 1));
            }
        }

        // Famílias: regra de cada item (portaria de PE, necessidade por pessoa/bebê ou mediana do RS).
        List<RespostaAntecipada.Material> lista = new ArrayList<>();
        for (EnchentePropriedades.ItemFamilia item : fam.itens()) {
            RespostaAntecipada.Material m = materialDaFamilia(item, familias, foraDeCasa, fracoes, entregas, dias);
            if (m != null && m.quantidade() > 0) {
                lista.add(m);
            }
        }

        return new RespostaAntecipada.Nivel(n.nivel(), n.cor(), n.nome(), cenario == null ? null : cenario.nome(), casas,
                pessoasAbrigo,
                new RespostaAntecipada.Lista(abrigo.isEmpty() ? 0 : 1, abrigo),
                new RespostaAntecipada.Lista(
                        lista.stream().mapToInt(RespostaAntecipada.Material::baseadoEmEventos).max().orElse(0),
                        lista));
    }

    /**
     * Quantidade de um item das famílias pela regra dele. null = item "taxa-rs" sem eventos suficientes.
     * Itens da portaria têm baseadoEmEventos = 0: a quantidade vem da norma, não de eventos passados.
     */
    private RespostaAntecipada.Material materialDaFamilia(EnchentePropriedades.ItemFamilia item, long familias,
                                                          long foraDeCasa, long fracoes, long entregas, int dias) {
        // Repetições no período: por entrega (a cada 15 dias) e/ou por dia.
        long vezes = (item.porEntrega() ? entregas : 1) * (item.porDia() ? dias : 1);
        return switch (item.regra()) {
            case REGRA_POR_FAMILIA -> norma(item, quantidade(familias * fracoes * vezes, item.quantidade()));
            case REGRA_POR_RESIDENCIA -> norma(item, quantidade(familias * vezes, item.quantidade()));
            case REGRA_POR_PESSOA_FORA -> norma(item, quantidade(foraDeCasa * vezes, item.quantidade()));
            case REGRA_POR_BEBE -> {
                // Fralda pela necessidade: só quem tem bebê precisa. Bebês = pessoas atingidas × fração de
                // crianças de 0 a 2 anos em Pelotas (Censo 2022, 3,04%). Depois fraldas -> pacotes.
                long bebes = bebes(familias);
                long fraldas = quantidade(bebes * vezes, item.quantidade());
                yield norma(item, Math.ceilDiv(fraldas, config.familias().fraldasPorPacote()));
            }
            case REGRA_TAXA_RS -> {
                TaxasEnchente.Taxa t = taxas.get(item.codigo());
                // Família atingida ~ casa atingida do Atlas (a taxa foi medida por casa danificada/destruída).
                yield t == null ? null : new RespostaAntecipada.Material(t.categoria(), t.material(),
                        quantidade(familias, t.porCasa()), t.unidade(), t.eventos());
            }
            default -> throw new IllegalStateException("Regra desconhecida no application.yml: " + item.regra()
                    + " (item " + item.codigo() + ")");
        };
    }

    /** Bebês de 0 a 2 anos entre as pessoas das famílias atingidas (pessoas = famílias × 2,48, para cima). */
    long bebes(long familias) {
        EnchentePropriedades.Familias fam = config.familias();
        long pessoas = quantidade(familias, fam.moradoresPorDomicilio());
        return BigDecimal.valueOf(pessoas).multiply(BigDecimal.valueOf(fam.bebes0a2Anos()))
                .divide(BigDecimal.valueOf(fam.populacao()), 0, RoundingMode.CEILING).longValueExact();
    }

    private static RespostaAntecipada.Material norma(EnchentePropriedades.ItemFamilia item, long q) {
        return new RespostaAntecipada.Material(item.categoria(), item.codigo(), q, item.unidade(), 0);
    }

    /** n × taxa, arredondado para cima, com conta exata (BigDecimal). */
    static long quantidade(long n, BigDecimal porUnidade) {
        return BigDecimal.valueOf(n).multiply(porUnidade).setScale(0, RoundingMode.CEILING).longValueExact();
    }
}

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
 * PREVISÃO PRINCIPAL ("previsao"): o nível previsto do São Gonçalo/Lagoa vira casas atingidas
 * (PrevisaoPelaAgua), as casas viram pessoas e as pessoas viram as listas de compra; a chuva define os
 * dias de atendimento. Cada centímetro de água e cada milímetro de chuva mudam o resultado.
 * Os 5 níveis (cenários do mapa de cotas, com o número EXATO de casas) vêm junto para comparar.
 * Com as casas (da previsão ou de um nível), duas listas:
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
    static final String REGRA_POR_CASA_DANIFICADA = "por-casa-danificada";
    static final String REGRA_POR_PESSOA_CASA_DANIFICADA = "por-pessoa-casa-danificada";
    static final String REGRA_TAXA_RS = "taxa-rs";

    /** A portaria conta "1 para cada fração de até 4 pessoas por família". */
    static final BigDecimal PESSOAS_POR_FRACAO = BigDecimal.valueOf(4);

    private static final Locale PT_BR = Locale.forLanguageTag("pt-BR");
    private static final Logger log = LoggerFactory.getLogger(PlanoAntecipadoService.class);

    private final EnchentePropriedades config;
    private final Map<String, TaxasEnchente.Taxa> taxas;
    private final Map<String, DadosEnchente.Cenario> cenarios;

    private final PrevisaoPelaAgua previsaoAgua;
    private final br.com.hackapel.antes.PrevisaoDanos previsaoDanos;

    public PlanoAntecipadoService(EnchentePropriedades config, TaxasEnchente taxas, DadosEnchente dados,
                                  PrevisaoPelaAgua previsaoAgua, br.com.hackapel.antes.PrevisaoDanos previsaoDanos) {
        this.config = config;
        this.previsaoAgua = previsaoAgua;
        this.previsaoDanos = previsaoDanos;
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

        // Chuva prevista -> dias de atendimento (vale para a previsão e para os 5 cenários).
        int dias = previsaoAgua.dias(pedido.chuvaPrevistaMm());
        // MODELO TREINADO (XGBoost): chuva, mês e histórico de Pelotas -> casas DANIFICADAS. Define a
        // reposição (limpeza, roupa de cama) na previsão e nos 5 cenários: o dano vem da chuva do evento.
        br.com.hackapel.antes.PrevisaoDanos.Danos d = previsaoDanos.prever(pedido.data(), pedido.chuvaPrevistaMm());
        long pessoasDanificadas = quantidade(d.casas(), config.familias().moradoresPorDomicilio());
        RespostaAntecipada.Danos danos = new RespostaAntecipada.Danos("XGBoost (Atlas Digital de Desastres + INMET)",
                d.casas(), d.casasMin(), d.casasMax(), pessoasDanificadas,
                d.eventosParecidos().stream().map(e -> new RespostaAntecipada.EventoParecido(
                        e.municipio(), e.uf(), e.data(), e.casas(), e.chuva3dMm())).toList());
        List<RespostaAntecipada.Nivel> niveis = config.niveis().stream()
                .map(n -> montarNivel(n, dias, danos)).toList();

        // PREVISÃO PRINCIPAL: nível da água -> casas atingidas -> pessoas -> compras. Sem nível de água
        // informado, usa as casas do cenário do aviso.
        PrevisaoPelaAgua.Estimativa est = previsaoAgua.estimar(pedido.nivelSaoGoncaloM(), pedido.nivelLagoaM());
        RespostaAntecipada.Previsao previsao = est != null
                ? montarPrevisao(est.base(), est.nivelAguaM(), est.casas(), est.casasMin(), est.casasMax(), dias, danos)
                : montarPrevisao("aviso", null, casasDoNivel(escolhido), casasDoNivel(escolhido),
                        casasDoNivel(escolhido), dias, danos);

        // O aviso do INMET mede chuva; em Pelotas quem alaga é a água. Se a previsão pela água indicar um
        // nível MAIS GRAVE que o aviso, o nível mais provável sobe (na dúvida, sobra). Nunca desce.
        int maisProvavel = Math.max(escolhido.nivel(), est != null ? previsao.nivelEquivalente() : 0);
        if (maisProvavel > escolhido.nivel()) {
            log.info(String.format(PT_BR, "Nível da água (%s a %.2f m) prevê %d casas, equivalente ao nível %d: "
                    + "mais grave que o aviso %s.", est.base(), est.nivelAguaM(), est.casas(), maisProvavel, aviso));
        }
        return new RespostaAntecipada(MUNICIPIO, TIPO, pedido.data(), aviso, pedido.nivelSaoGoncaloM(),
                pedido.nivelLagoaM(), pedido.chuvaPrevistaMm(), maisProvavel, previsao, niveis);
    }

    private int casasDoNivel(EnchentePropriedades.Nivel n) {
        DadosEnchente.Cenario c = n.cenario() == null || n.cenario().isBlank() ? null : cenarios.get(n.cenario());
        return c == null ? 0 : c.casas();
    }

    /** Nível do mapa (1 a 5) com número de casas mais próximo do previsto. */
    int nivelEquivalente(int casas) {
        EnchentePropriedades.Nivel maisPerto = config.niveis().get(0);
        for (EnchentePropriedades.Nivel n : config.niveis()) {
            if (Math.abs(casasDoNivel(n) - casas) < Math.abs(casasDoNivel(maisPerto) - casas)) {
                maisPerto = n;
            }
        }
        return maisPerto.nivel();
    }

    RespostaAntecipada.Previsao montarPrevisao(String base, Double nivelAguaM, int casas, int casasMin,
                                               int casasMax, int dias, RespostaAntecipada.Danos danos) {
        Listas l = listasPara(casas, dias, danos);
        long pessoas = quantidade(casas, config.familias().moradoresPorDomicilio());
        return new RespostaAntecipada.Previsao(base, nivelAguaM, casas, casasMin, casasMax, pessoas,
                l.pessoasAbrigo(), l.familias(), l.foraDeCasa(), dias, nivelEquivalente(casas), danos,
                l.abrigo(), l.familiasAtingidas());
    }

    RespostaAntecipada.Nivel montarNivel(EnchentePropriedades.Nivel n, int dias, RespostaAntecipada.Danos danos) {
        DadosEnchente.Cenario cenario = n.cenario() == null || n.cenario().isBlank() ? null : cenarios.get(n.cenario());
        if (n.cenario() != null && !n.cenario().isBlank() && cenario == null) {
            throw new IllegalStateException("Nível " + n.nivel() + " aponta para um cenário que não existe: " + n.cenario());
        }
        int casas = cenario == null ? 0 : cenario.casas();
        Listas l = listasPara(casas, dias, danos);
        return new RespostaAntecipada.Nivel(n.nivel(), n.cor(), n.nome(), cenario == null ? null : cenario.nome(), casas,
                l.pessoasAbrigo(), l.abrigo(), l.familiasAtingidas());
    }

    /** Pessoas e as duas listas de compra para um número de casas atingidas e de dias de atendimento. */
    record Listas(long pessoasAbrigo, long familias, long foraDeCasa, RespostaAntecipada.Lista abrigo,
                  RespostaAntecipada.Lista familiasAtingidas) {
    }

    Listas listasPara(int casas, int dias, RespostaAntecipada.Danos danos) {
        EnchentePropriedades.Referencia ref = config.referencia();
        EnchentePropriedades.Familias fam = config.familias();

        // Pessoas e famílias do nível: números reais de 2024, proporcionais às casas (para cima).
        long pessoasAbrigo = ServicoEnchente.escalar(ref.pessoasEmAbrigos(), casas, ref.casas());
        long familias = ServicoEnchente.escalar(ref.familiasAtingidas(), casas, ref.casas());
        long foraDeCasa = ServicoEnchente.escalar(ref.pessoasForaDeCasa(), casas, ref.casas());

        // Duração: com 15 dias e entrega a cada 15 dias = 1 entrega; com 30 dias seriam 2.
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

        // Dano (XGBoost) limitado às casas atingidas pela água: não há casa danificada pela enchente sem
        // água chegando nela (no verde, 0 casas atingidas = 0 danificadas).
        long casasDanificadas = Math.min(danos.casas(), casas);
        long pessoasDanificadas = casasDanificadas == danos.casas() ? danos.pessoas()
                : quantidade(casasDanificadas, fam.moradoresPorDomicilio());

        // Famílias: regra de cada item (portaria de PE, necessidade por pessoa/bebê ou mediana do RS).
        List<RespostaAntecipada.Material> lista = new ArrayList<>();
        for (EnchentePropriedades.ItemFamilia item : fam.itens()) {
            RespostaAntecipada.Material m = materialDaFamilia(item, familias, foraDeCasa, fracoes, entregas, dias,
                    casasDanificadas, pessoasDanificadas);
            if (m != null && m.quantidade() > 0) {
                lista.add(m);
            }
        }

        return new Listas(pessoasAbrigo, familias, foraDeCasa,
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
                                                          long foraDeCasa, long fracoes, long entregas, int dias,
                                                          long casasDanificadas, long pessoasDanificadas) {
        // Repetições no período: por entrega (a cada 15 dias) e/ou por dia.
        long vezes = (item.porEntrega() ? entregas : 1) * (item.porDia() ? dias : 1);
        return switch (item.regra()) {
            case REGRA_POR_FAMILIA -> norma(item, quantidade(familias * fracoes * vezes, item.quantidade()));
            case REGRA_POR_RESIDENCIA -> norma(item, quantidade(familias * vezes, item.quantidade()));
            case REGRA_POR_PESSOA_FORA -> norma(item, quantidade(foraDeCasa * vezes, item.quantidade()));
            // Reposição pelo dano previsto pelo modelo treinado (casas danificadas e suas pessoas).
            case REGRA_POR_CASA_DANIFICADA -> norma(item, quantidade(casasDanificadas * vezes, item.quantidade()));
            case REGRA_POR_PESSOA_CASA_DANIFICADA -> norma(item, quantidade(pessoasDanificadas * vezes, item.quantidade()));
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

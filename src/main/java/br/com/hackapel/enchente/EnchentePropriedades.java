package br.com.hackapel.enchente;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;
import java.util.List;

/**
 * Configuração do plano de enchente (prefixo "enchente." no application.properties).
 * Os valores de 2024 ficam no arquivo, com a fonte em comentário, para a Defesa Civil poder
 * conferir e corrigir sem mexer no código.
 *
 * @param arquivoCenarios      dados/gerados/enchente_cenarios.csv
 * @param arquivoMicrorregioes dados/gerados/enchente_microrregioes.csv
 * @param arquivoEquipamentos  dados/gerados/enchente_equipamentos.csv
 * @param arquivoCamadas       dados/gerados/enchente_camadas.geojson
 * @param abrigos              quantos abrigos sugerir e de quantas microrregiões medir a distância
 * @param referencia           números reais da enchente de 2024 (casas e pessoas)
 * @param materiais            compras emergenciais de 2024 (LicitaCon)
 * @param fontes               de onde vem cada dado, mostrado na resposta
 */
@ConfigurationProperties(prefix = "enchente")
public record EnchentePropriedades(
        String arquivoCenarios,
        String arquivoMicrorregioes,
        String arquivoEquipamentos,
        String arquivoCamadas,
        Abrigos abrigos,
        Referencia referencia,
        List<MaterialReferencia> materiais,
        List<String> fontes,
        List<Nivel> niveis,
        Familias familias,
        PrevisaoAgua previsaoAgua) {

    public record Abrigos(int quantidade, int microrregioesReferencia) {
    }

    /** Enchente de 2024 em Pelotas. */
    public record Referencia(int casas, int pessoasEmAbrigos, int pessoasForaDeCasa, int familiasAtingidas) {
    }

    /**
     * Quantidade comprada em 2024 de um material.
     * codigo/categoriaCodigo: nomes usados na lista antecipada; material sem código fica fora dela.
     * porPessoa: se preenchido, a lista antecipada usa NECESSIDADE = pessoas no abrigo × porPessoa
     *            (ex.: 1 colchão por pessoa), e não a proporção da compra de 2024.
     * porDia:    se true, a necessidade ainda é multiplicada pelos dias de atendimento (ex.: lanche).
     */
    public record MaterialReferencia(String categoria, String material, long quantidade, String unidade,
                                     String codigo, String categoriaCodigo, Integer porPessoa, Boolean porDia) {

        boolean multiplicaPorDia() {
            return Boolean.TRUE.equals(porDia);
        }
    }

    /** Nível de aviso (1 verde a 5 roxo) e o cenário do mapa que ele representa ("" = sem casas). */
    public record Nivel(int nivel, String cor, String nome, String cenario) {
    }

    /**
     * Materiais para as famílias atingidas.
     *
     * @param arquivoTaxas          taxas por casa das compras do RS (para os itens "taxa-rs")
     * @param minEventos            item "taxa-rs" com menos eventos fica fora
     * @param moradoresPorDomicilio média de Pelotas (IBGE, Censo 2022)
     * @param dias                  dias de atendimento considerados na conta
     * @param intervaloEntregaDias  de quantos em quantos dias os itens "por-entrega" são entregues de novo
     * @param bebes0a2Anos          crianças de 0 a 2 anos em Pelotas (Censo 2022), para a fralda
     * @param populacao             população de Pelotas (Censo 2022): bebês ÷ população = 3,04%
     * @param fraldasPorPacote      para converter fraldas em pacotes
     * @param itens                 os materiais, na ordem em que aparecem na resposta
     */
    public record Familias(String arquivoTaxas, int minEventos, BigDecimal moradoresPorDomicilio, int dias,
                           int intervaloEntregaDias, int bebes0a2Anos, int populacao, int fraldasPorPacote,
                           List<ItemFamilia> itens) {
    }

    /**
     * Um material da lista das famílias e a regra que dá a quantidade.
     *
     * @param regra       por-familia, por-residencia, por-pessoa-fora-de-casa, por-bebe ou taxa-rs
     * @param quantidade  quanto por família/residência/pessoa/bebê (não usado em taxa-rs)
     * @param porEntrega  true = repete a cada intervaloEntregaDias
     * @param porDia      true = multiplica pelos dias de atendimento (ex.: fraldas por dia)
     */
    public record ItemFamilia(String codigo, String categoria, String unidade, String regra, BigDecimal quantidade,
                              boolean porEntrega, boolean porDia) {
    }

    /**
     * Previsão pelo nível da água: cada régua (São Gonçalo, Lagoa) vira casas atingidas por uma reta entre
     * o nível sem casas alagadas e o pico de 2024 (10.680 casas). A chuva aumenta os dias de atendimento.
     */
    public record PrevisaoAgua(Regua saoGoncalo, Regua lagoa, int casasMaximas, Chuva chuva) {
    }

    /**
     * @param semCasasM  nível (m) em que ainda não há casas alagadas
     * @param pico2024M  valores publicados do pico de 2024 (m); mais de um = faixa mínima e máxima
     */
    public record Regua(BigDecimal semCasasM, List<BigDecimal> pico2024M) {
    }

    /** Até "ateMm" de chuva: os dias de familias.dias; cada "aCadaMm" a mais (ou fração): +"diasExtra". */
    public record Chuva(int ateMm, int aCadaMm, int diasExtra) {
    }
}

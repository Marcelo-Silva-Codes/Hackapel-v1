package br.com.hackapel.enchente;

import java.util.List;

/**
 * Resposta do GET /api/enchente/cenarios/{id}: o plano de resposta para um cenário de enchente.
 *
 * @param cenario               id do cenário
 * @param nome                  descrição do cenário
 * @param base                  "dados reais" (igual a 2024) ou "estimativa proporcional a 2024"
 * @param fatorEscala           casas do cenário ÷ casas de 2024 (1,0 em igual_2024)
 * @param casas                 casas atingidas
 * @param pessoas               pessoas e famílias (2024 × fator)
 * @param microrregioes         as 10 microrregiões com mais casas atingidas
 * @param equipamentosAtingidos UBS, escolas e hospitais na área do cenário
 * @param abrigosCandidatos     escolas fora da área abaixo de 4 m, mais perto das áreas atingidas
 * @param materiais             compras de 2024 × fator
 * @param fontes                de onde vem cada número
 */
public record RespostaCenario(
        String cenario,
        String nome,
        String base,
        double fatorEscala,
        Casas casas,
        Pessoas pessoas,
        List<MicrorregiaoAtingida> microrregioes,
        List<EquipamentoAtingido> equipamentosAtingidos,
        List<AbrigoCandidato> abrigosCandidatos,
        List<MaterialCenario> materiais,
        List<String> fontes) {

    /** semCota: casas alagadas em 2024 fora das áreas baixas do decreto (só aparece em igual_2024). */
    public record Casas(int total, int dentroDique, int foraDique, int semCota) {
    }

    public record Pessoas(long emAbrigos, long foraDeCasa, long familiasAtingidas) {
    }

    public record MicrorregiaoAtingida(String nome, int casas) {
    }

    public record EquipamentoAtingido(String tipo, String nome, String faixaCota, boolean alagadoEm2024) {
    }

    public record AbrigoCandidato(String nome, String tipo, String endereco, double distanciaKm) {
    }

    public record MaterialCenario(String categoria, String material, long quantidade, String unidade) {
    }

    /** Item da lista do GET /api/enchente/cenarios. */
    public record Resumo(String id, String nome, int casas, int dentroDique, int foraDique) {
    }
}

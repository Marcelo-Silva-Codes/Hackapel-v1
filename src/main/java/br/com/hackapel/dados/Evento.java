package br.com.hackapel.dados;

import java.time.LocalDate;

/**
 * Um desastre registrado no Atlas Digital de Desastres (uma linha do CSV).
 *
 * É um "record": uma classe só de dados, imutável. O Java cria sozinho o construtor,
 * os métodos de acesso (evento.tipo(), evento.desalojados()...), equals, hashCode e toString.
 *
 * @param data              data do evento
 * @param municipio         nome do município
 * @param uf                sigla do estado
 * @param regiao            região do Brasil (Sul, Sudeste, Nordeste, Norte, Centro-oeste)
 * @param codIbge           código IBGE do município (7 dígitos), usado para juntar com a população
 * @param tipo              tipo do desastre (enxurrada, chuva_intensa, inundacao, vendaval,
 *                          granizo, alagamento, tornado)
 * @param status            "Reconhecido" (reconhecido pelo governo federal) ou "Registro"
 * @param desalojados       pessoas que saíram de casa e foram para casa de parentes ou amigos
 * @param desabrigados      pessoas que saíram de casa e precisaram de abrigo público
 * @param casasDanificadas  unidades habitacionais danificadas
 * @param casasDestruidas   unidades habitacionais destruídas
 * @param valorHabitacao    prejuízo em habitação, em R$ corrigidos para dez/2024
 */
public record Evento(
        LocalDate data,
        String municipio,
        String uf,
        String regiao,
        String codIbge,
        String tipo,
        String status,
        int desalojados,
        int desabrigados,
        int casasDanificadas,
        int casasDestruidas,
        double valorHabitacao) {

    /**
     * O que o modelo prevê: total de casas atingidas.
     * Somamos danificadas e destruídas porque, para comprar material, as duas
     * precisam de reparo ou reconstrução.
     */
    public int casas() {
        return casasDanificadas + casasDestruidas;
    }
}

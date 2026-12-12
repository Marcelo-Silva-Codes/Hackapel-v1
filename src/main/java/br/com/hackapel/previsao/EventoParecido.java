package br.com.hackapel.previsao;

import br.com.hackapel.dados.Evento;

import java.time.LocalDate;

/**
 * Um evento passado parecido com o informado, mostrado para o gestor conferir a previsão
 * com casos reais.
 *
 * @param distancia quanto mais perto de 0, mais parecido (distância nas entradas padronizadas)
 */
public record EventoParecido(
        LocalDate data,
        String municipio,
        String uf,
        String regiao,
        String tipo,
        int desalojados,
        int desabrigados,
        int casas,
        double distancia) {

    static EventoParecido de(Evento e, double distancia) {
        return new EventoParecido(e.data(), e.municipio(), e.uf(), e.regiao(), e.tipo(),
                e.desalojados(), e.desabrigados(), e.casas(), distancia);
    }
}

package br.com.hackapel.antes;

import java.time.LocalDate;

/**
 * Um evento do Atlas com o clima medido pela estação do INMET mais próxima
 * (uma linha de dados/gerados/eventos_com_clima.csv, gerado por scripts/gerar_eventos_clima.py).
 *
 * @param casas      casas danificadas + destruídas (o que o modelo prevê)
 * @param populacao  população do município (Censo 2022)
 * @param chuvaDia   chuva no dia do evento, em mm (dia de Brasília)
 * @param chuva3d    chuva da véspera ao dia seguinte, em mm
 * @param rajadaMax  maior rajada de vento desses 3 dias, em m/s
 */
public record EventoClima(
        LocalDate data,
        String municipio,
        String uf,
        String regiao,
        String codIbge,
        String tipo,
        int casas,
        int populacao,
        String estacao,
        double distanciaKm,
        double chuvaDia,
        double chuva3d,
        double rajadaMax) {
}

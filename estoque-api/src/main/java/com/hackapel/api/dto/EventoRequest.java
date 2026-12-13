package com.hackapel.api.dto;

public record EventoRequest(
        String tipoEvento,
        Double ventoMaxKmh,
        Double chuvaAcumuladaMm,
        Double nivelMaxLagoaM,
        Integer numeroChamados,
        Boolean dadoSimulado
) {}

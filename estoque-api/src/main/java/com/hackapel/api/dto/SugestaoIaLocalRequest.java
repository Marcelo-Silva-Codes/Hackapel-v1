package com.hackapel.api.dto;

public record SugestaoIaLocalRequest(
        String material,
        Integer quantidadeSugerida,
        Integer faixaMinima,
        Integer faixaMaxima,
        String mensagem
) {}

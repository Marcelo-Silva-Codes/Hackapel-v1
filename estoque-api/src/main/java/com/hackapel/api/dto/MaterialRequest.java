package com.hackapel.api.dto;

public record MaterialRequest(
        String nome,
        String unidade,
        Integer quantidadeAtual,
        Integer estoqueMinimo
) {}

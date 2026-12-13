package com.hackapel.api.dto;

public record MovimentacaoEstoqueRequest(
        Integer deltaQuantidade // ex: -15 para saída/consumo, +50 para entrada/compra
) {}

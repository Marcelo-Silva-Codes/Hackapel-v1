package com.hackapel.api.service;

import java.text.Normalizer;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Liga o nome de um item da nota fiscal ao código do material usado na previsão (ex.: "CESTA BASICA
 * 25KG ALIMENTOS" -> "CESTA_BASICA").
 *
 * Por quê: o front cruza "necessário" (previsão) com "saldo" (estoque) pelo nome. Se a nota entrar
 * como "CESTA BASICA 25KG", o estoque não casa com a previsão. Com o código, casa.
 *
 * Regra por palavras-chave (sem IA), na ordem da tabela: a primeira que bater vence. A ordem importa:
 * "LENÇOL P/ COLCHÃO" é lençol, não colchão; "ÁGUA SANITÁRIA" não é água mineral.
 * Item que não bate com nenhuma fica com o nome da nota: o gestor revisa antes de confirmar.
 */
public final class MapeadorMateriais {

    private static final Map<Pattern, String> REGRAS = new LinkedHashMap<>();

    static {
        regra("\\bLENCO(L|IS)\\b", "LENCOL");
        regra("\\bTRAVESSEIRO", "TRAVESSEIRO");
        regra("\\bCOBERTO(R|RES)\\b|\\bMANTAS?\\b|\\bCOBERTAS?\\b", "COBERTOR");
        regra("\\bCOLCHA", "COLCHAO");
        regra("\\bCESTAS?\\b", "CESTA_BASICA");
        regra("\\bAGUA SANITARIA|\\bHIPOCLORITO", "AGUA_SANITARIA_2L");
        regra("\\bAGUA\\b", "AGUA_MINERAL");
        regra("\\bKITS?\\b.*\\bHIGIENE|\\bHIGIENE PESSOAL", "KIT_HIGIENE");
        regra("\\bKITS?\\b.*\\bLIMPEZA", "KIT_LIMPEZA");
        regra("\\bFRALDA", "FRALDA");
        regra("\\bSABAO EM PO\\b|\\bSABAO PO\\b", "SABAO_EM_PO");
        regra("\\bDETERGENTE", "DETERGENTE");
        regra("\\bPANOS?\\b", "PANO_LIMPEZA");
        regra("\\bESPONJA", "ESPONJA");
        regra("\\bGLP\\b|\\bGAS\\b|\\bBOTIJ", "GAS_GLP_13KG");
        regra("\\bCHUVEIRO", "CHUVEIRO");
        regra("\\bBOTAS?\\b", "BOTA_BORRACHA");
        regra("\\bLANCHES?\\b", "LANCHE");
    }

    private MapeadorMateriais() {
    }

    private static void regra(String expressao, String codigo) {
        REGRAS.put(Pattern.compile(expressao), codigo);
    }

    /** Código do material da previsão para este nome, se algum bater. */
    public static Optional<String> codigoPara(String nomeNaNota) {
        if (nomeNaNota == null || nomeNaNota.isBlank()) {
            return Optional.empty();
        }
        String n = semAcento(nomeNaNota).toUpperCase();
        // Já é um dos códigos (ex.: a IA devolveu "CESTA_BASICA")? Usa direto.
        if (REGRAS.containsValue(n.trim())) {
            return Optional.of(n.trim());
        }
        String texto = n.replace('_', ' ');
        return REGRAS.entrySet().stream()
                .filter(e -> e.getKey().matcher(texto).find())
                .map(Map.Entry::getValue)
                .findFirst();
    }

    /** Nome com que o item entra no estoque: o código, se houver; senão o nome da nota em maiúsculas. */
    public static String nomeNoEstoque(String nomeNaNota) {
        return codigoPara(nomeNaNota).orElse(nomeNaNota == null ? "" : nomeNaNota.trim().toUpperCase());
    }

    /** Os códigos conhecidos (vão no pedido à IA para ela já devolver o código). */
    public static String codigosConhecidos() {
        return String.join(", ", REGRAS.values());
    }

    static String semAcento(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    }
}

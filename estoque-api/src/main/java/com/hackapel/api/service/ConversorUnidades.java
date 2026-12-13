package com.hackapel.api.service;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Converte a quantidade da nota para a unidade do estoque quando a descrição permite.
 *
 * Por quê: a nota pode vir em "300 UN" de "ÁGUA MINERAL 5L" e o estoque contar água em LITROS. Somar
 * 300 aos litros estaria errado; o certo é 300 × 5 = 1.500 L. Hoje só existe conversão de volume para
 * litros (o caso real da água); outras diferenças de unidade só geram um aviso na prévia.
 */
public final class ConversorUnidades {

    /** Volume de uma embalagem: "5L", "500 ML", "1,5 LITRO", "20 LTS". */
    private static final Pattern VOLUME = Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s*(ML|LITROS?|LTS?|L)\\b");
    /** Embalagens por fardo/caixa/pacote: "FARDO COM 12", "CX C/ 6", "PCT 12 X 500ML". */
    private static final Pattern POR_FARDO =
            Pattern.compile("\\b(?:FARDOS?|CAIXAS?|CX|PACOTES?|PCT|FD)\\s*(?:COM|C/|DE|CONTENDO)?\\s*(\\d+)\\b|(\\d+)\\s*X\\s*\\d");

    private ConversorUnidades() {
    }

    /** Siglas diferentes para a mesma unidade (notas usam PCT, o estoque usa PAC, etc.). */
    private static final java.util.Map<String, String> SINONIMOS = java.util.Map.ofEntries(
            java.util.Map.entry("UN", "UN"), java.util.Map.entry("UND", "UN"), java.util.Map.entry("UNID", "UN"),
            java.util.Map.entry("UNIDADE", "UN"), java.util.Map.entry("UNIDADES", "UN"), java.util.Map.entry("KIT", "UN"),
            java.util.Map.entry("PAC", "PAC"), java.util.Map.entry("PCT", "PAC"), java.util.Map.entry("PACOTE", "PAC"),
            java.util.Map.entry("CX", "CX"), java.util.Map.entry("CAIXA", "CX"),
            java.util.Map.entry("L", "L"), java.util.Map.entry("LT", "L"), java.util.Map.entry("LTS", "L"),
            java.util.Map.entry("LITRO", "L"), java.util.Map.entry("LITROS", "L"),
            java.util.Map.entry("PAR", "PAR"), java.util.Map.entry("PR", "PAR"),
            java.util.Map.entry("GAL", "GAL"), java.util.Map.entry("GALAO", "GAL"));

    /** true se as duas siglas são a mesma unidade (ex.: "PCT" e "PAC"). */
    public static boolean mesmaUnidade(String a, String b) {
        return canonica(a).equals(canonica(b));
    }

    private static String canonica(String u) {
        String x = u == null ? "" : MapeadorMateriais.semAcento(u).trim().toUpperCase(Locale.ROOT);
        return SINONIMOS.getOrDefault(x, x);
    }

    public static boolean ehLitro(String unidade) {
        String u = unidade == null ? "" : unidade.trim().toUpperCase(Locale.ROOT);
        return u.equals("L") || u.equals("LT") || u.equals("LTS") || u.equals("LITRO") || u.equals("LITROS");
    }

    /** Litros em UMA unidade do item da nota (ex.: "AGUA MINERAL 5L" -> 5; "FARDO C/ 12 X 500ML" -> 6). */
    public static Optional<BigDecimal> litrosPorUnidade(String descricao) {
        if (descricao == null) return Optional.empty();
        String d = MapeadorMateriais.semAcento(descricao).toUpperCase(Locale.ROOT);
        Matcher v = VOLUME.matcher(d);
        if (!v.find()) return Optional.empty();
        BigDecimal litros = new BigDecimal(v.group(1).replace(',', '.'));
        if (v.group(2).equals("ML")) litros = litros.movePointLeft(3);
        Matcher f = POR_FARDO.matcher(d);
        if (f.find()) {
            litros = litros.multiply(new BigDecimal(f.group(1) != null ? f.group(1) : f.group(2)));
        }
        return Optional.of(litros);
    }
}

package br.com.hackapel.enchente;

/**
 * Regra de cada cenário: quem fica debaixo d'água.
 * É a MESMA regra usada em scripts/gerar_enchente.py para contar as casas; aqui ela vale
 * para os equipamentos (UBS, escolas, hospitais).
 *
 * As faixas de cota do Decreto 7.072/2025 são "0-2" (0 a 2 m) e "2-4" (2 a 4 m).
 * "Abaixo de 4 m" = as duas faixas juntas.
 */
public final class RegrasCenario {

    public static final String FORA_DO_DIQUE = "Fora do Dique";
    public static final String IGUAL_2024 = "igual_2024";

    private RegrasCenario() {
    }

    /**
     * @param cenario   id do cenário
     * @param faixaCota "0-2", "2-4" ou "nenhuma"
     * @param local     "Dentro do Dique", "Fora do Dique" ou vazio
     * @param alagado   se foi atingido em 2024 (lista oficial)
     */
    public static boolean atinge(String cenario, String faixaCota, String local, boolean alagado) {
        boolean faixa02 = "0-2".equals(faixaCota);
        boolean abaixo4 = faixa02 || "2-4".equals(faixaCota);
        boolean fora = FORA_DO_DIQUE.equals(local);
        return switch (cenario) {
            case "cota_0_2_fora_dique" -> faixa02 && fora;
            case "abaixo_4_fora_dique" -> abaixo4 && fora;   // o dique segura: só o lado de fora alaga
            case "cota_0_2" -> faixa02;
            case IGUAL_2024 -> alagado;
            case "abaixo_4" -> abaixo4;                       // o dique falha: tudo abaixo de 4 m alaga
            default -> throw new IllegalArgumentException("Cenário desconhecido: " + cenario);
        };
    }
}

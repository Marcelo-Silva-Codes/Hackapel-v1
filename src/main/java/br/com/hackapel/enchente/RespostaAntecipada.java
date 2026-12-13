package br.com.hackapel.enchente;

import java.time.LocalDate;
import java.util.List;

/**
 * Resposta do POST /api/previsao/antecipada: a lista de compras de cada nível de severidade.
 *
 * @param nivelSaoGoncaloM  nível do Canal São Gonçalo informado pelo gestor (m), devolvido como veio
 * @param nivelLagoaM       nível da Lagoa dos Patos informado (m), devolvido como veio
 * @param chuvaPrevistaMm   chuva prevista informada (mm), devolvida como veio
 * @param nivelMaisProvavel o nível do aviso informado pelo gestor, ou um mais grave se a régua do
 *                          São Gonçalo informada indicar; os outros níveis vêm junto para o caso de
 *                          o previsto não se confirmar
 *
 * A resposta traz só os números. De onde cada um vem (fontes e regras) está documentado nos
 * comentários do application.yml e em docs/pendencias.md.
 */
public record RespostaAntecipada(
        String municipio,
        String tipo,
        LocalDate data,
        String avisoInmet,
        Double nivelSaoGoncaloM,
        Double nivelLagoaM,
        Double chuvaPrevistaMm,
        int nivelMaisProvavel,
        List<Nivel> niveis) {

    /**
     * @param cenario          descrição do cenário do mapa (null no verde)
     * @param casas            casas atingidas no cenário (contagem exata no mapa)
     * @param pessoasEmAbrigos 683 pessoas de 2024 × casas ÷ 10.680, para cima
     * @param abrigo           o que montar nos abrigos (base: Pelotas 2024)
     * @param familiasAtingidas o que distribuir às famílias (base: prefeituras do RS)
     */
    public record Nivel(int nivel, String cor, String nome, String cenario, int casas, long pessoasEmAbrigos,
                        Lista abrigo, Lista familiasAtingidas) {
    }

    /**
     * @param baseadoEmEventos quantos eventos reais sustentam a lista (o maior entre os materiais)
     */
    public record Lista(int baseadoEmEventos, List<Material> materiais) {
    }

    /**
     * @param baseadoEmEventos eventos reais por trás da taxa deste material (0 = quantidade vem de norma,
     *                         como a Portaria SDS-PE 2976/2025, e não de eventos passados)
     */
    public record Material(String categoria, String material, long quantidade, String unidade, int baseadoEmEventos) {
    }
}

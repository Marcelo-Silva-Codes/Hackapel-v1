package br.com.hackapel.enchente;

import java.time.LocalDate;
import java.util.List;

/**
 * Resposta do POST /api/previsao/antecipada: a lista de compras de cada nível de severidade.
 *
 * @param nivelSaoGoncaloM  nível do Canal São Gonçalo informado pelo gestor (m), devolvido como veio
 * @param nivelLagoaM       nível da Lagoa dos Patos informado (m), devolvido como veio
 * @param chuvaPrevistaMm   chuva prevista informada (mm), devolvida como veio
 * @param nivelMaisProvavel o nível do aviso informado pelo gestor, ou um mais grave se a previsão pelo
 *                          nível da água indicar; os outros níveis vêm junto para comparar
 * @param previsao          PREVISÃO PRINCIPAL: casas, pessoas e compras pelo nível da água e pela chuva
 *                          informados (muda a cada centímetro/milímetro). Sem nível de água informado,
 *                          usa as casas do nível do aviso
 * @param niveis            os 5 cenários do mapa de cotas, para comparar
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
        Previsao previsao,
        List<Nivel> niveis) {

    /**
     * A previsão para os dados informados.
     *
     * @param base              "sao_goncalo", "lagoa" (régua usada) ou "aviso" (sem nível de água informado)
     * @param nivelAguaM        o nível da régua usada (null na base "aviso")
     * @param casas             casas atingidas previstas (valor central)
     * @param casasMin          mínimo da faixa (pelos diferentes picos publicados de 2024)
     * @param casasMax          máximo da faixa
     * @param pessoasAtingidas  casas × 2,48 moradores por domicílio (Censo 2022)
     * @param pessoasEmAbrigos  proporção de 2024 (683 para 10.680 casas)
     * @param familias          famílias atendidas, proporção de 2024 (8.000 para 10.680 casas)
     * @param pessoasForaDeCasa proporção de 2024 (2.000 para 10.680 casas)
     * @param diasAtendimento   15 dias até 50 mm de chuva; +5 a cada 50 mm a mais
     * @param nivelEquivalente  nível do mapa (1 a 5) com número de casas mais próximo do previsto
     * @param danos             casas DANIFICADAS previstas pelo modelo treinado (XGBoost), pela chuva
     */
    public record Previsao(String base, Double nivelAguaM, int casas, int casasMin, int casasMax,
                           long pessoasAtingidas, long pessoasEmAbrigos, long familias, long pessoasForaDeCasa,
                           int diasAtendimento, int nivelEquivalente, Danos danos,
                           Lista abrigo, Lista familiasAtingidas) {
    }

    /**
     * Previsão do modelo treinado (XGBoost com 4.706 desastres do Brasil com clima, regra de monotonia).
     *
     * @param modelo           nome do modelo, para a tela
     * @param casas            casas danificadas ou destruídas previstas (valor central)
     * @param casasMin         mínimo da faixa de 10–90% (erros em validação cruzada)
     * @param casasMax         máximo da faixa
     * @param pessoas          pessoas dessas casas (× 2,48): base da reposição de roupa de cama
     * @param eventosParecidos inundações passadas no Sul mais parecidas (população e chuva)
     */
    public record Danos(String modelo, int casas, int casasMin, int casasMax, long pessoas,
                        List<EventoParecido> eventosParecidos) {
    }

    public record EventoParecido(String municipio, String uf, LocalDate data, int casas, double chuva3dMm) {
    }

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

package br.com.hackapel.ia;

import br.com.hackapel.previsao.EventoParecido;
import br.com.hackapel.previsao.Material;
import br.com.hackapel.previsao.ModeloPrevisao;
import br.com.hackapel.previsao.MontadorEntradas;
import br.com.hackapel.previsao.PedidoPrevisao;
import br.com.hackapel.previsao.Peso;
import br.com.hackapel.previsao.RespostaPrevisao;
import br.com.hackapel.previsao.ServicoPrevisao;
import br.com.hackapel.previsao.TaxasCompras;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Pede à IA generativa uma explicação da previsão em português simples.
 *
 * Divisão de papéis:
 *   - o MODELO ESTATÍSTICO calcula todos os números (casas, faixa, materiais);
 *   - a IA só ESCREVE, usando os números que mandamos no prompt.
 *
 * Duas proteções contra números inventados:
 *   1. a instrução proíbe usar qualquer número que não esteja nos dados e proíbe fazer contas;
 *   2. depois da resposta, conferimos automaticamente: todo número do texto da IA tem que
 *      aparecer no prompt. Os que não aparecem são listados em "numerosForaDoPrompt".
 *
 * Se a IA falhar, a previsão continua sendo devolvida, só sem a explicação.
 */
@Service
public class ExplicacaoService {

    private static final Logger log = LoggerFactory.getLogger(ExplicacaoService.class);

    static final String INSTRUCAO_SISTEMA = """
            Você ajuda a Defesa Civil de um município brasileiro. Explique, em português simples, para um
            gestor público sem formação em estatística, a previsão de casas atingidas e de materiais que um
            modelo estatístico calculou para um novo evento climático.

            Regras obrigatórias:
            - Use SOMENTE números que aparecem nos dados enviados, escritos exatamente como estão.
            - NÃO faça contas: não some, não subtraia, não calcule médias, porcentagens ou proporções novas.
            - NÃO sugira quantidades diferentes das calculadas pelo modelo.
            - Se algo não estiver nos dados, diga que não há essa informação.

            Estrutura (até 4 parágrafos curtos, sem tabelas e sem títulos):
            1. O que a previsão diz: casas previstas e a faixa de mínimo e máximo.
            2. Por que a faixa é larga e quanto o modelo costuma errar.
            3. O que mais pesou na estimativa e como os eventos passados parecidos se comparam.
            4. Os materiais sugeridos, dizendo de onde vem a taxa por casa e que ela deve ser confirmada.
            """;

    /** Números no texto: 1874, 1.874, 0,74, 2024... */
    private static final Pattern NUMERO = Pattern.compile("\\d+(?:[.,]\\d+)*");

    private final ServicoPrevisao servicoPrevisao;
    private final ModeloPrevisao modelo;
    private final LlmClient llm;

    public ExplicacaoService(ServicoPrevisao servicoPrevisao, ModeloPrevisao modelo, LlmClient llm) {
        this.servicoPrevisao = servicoPrevisao;
        this.modelo = modelo;
        this.llm = llm;
    }

    public RespostaExplicacao explicar(PedidoPrevisao pedido) {
        // 1. A previsão é sempre calculada primeiro e não depende da IA.
        RespostaPrevisao previsao = servicoPrevisao.prever(pedido);
        String prompt = montarPrompt(previsao);

        // 2. A IA escreve a explicação; se falhar, seguimos sem ela.
        try {
            LlmClient.RespostaLlm resposta = llm.conversar(INSTRUCAO_SISTEMA, prompt);
            List<String> foraDoPrompt = numerosForaDoPrompt(resposta.texto(), prompt);
            if (!foraDoPrompt.isEmpty()) {
                log.warn("A explicação citou números que não estavam no prompt: {}", foraDoPrompt);
            }
            return new RespostaExplicacao(previsao, resposta.texto(), resposta.modeloUsado(), foraDoPrompt, null);
        } catch (RuntimeException e) {
            log.warn("Explicação indisponível: {}", e.getMessage());
            return new RespostaExplicacao(previsao, null, null, List.of(),
                    "Explicação indisponível no momento (" + e.getMessage() + "). A previsão acima continua válida.");
        }
    }

    /**
     * Monta o texto com os dados da previsão. Números inteiros sem separador de milhar,
     * para a IA copiar e para a conferência automática comparar com facilidade.
     */
    String montarPrompt(RespostaPrevisao p) {
        StringBuilder s = new StringBuilder();
        s.append("DADOS DO EVENTO INFORMADO\n")
                .append("- Tipo: ").append(p.tipo()).append('\n')
                .append("- Região: ").append(p.regiao()).append('\n')
                .append("- Desalojados: ").append(p.desalojados()).append('\n')
                .append("- Desabrigados: ").append(p.desabrigados()).append("\n\n");

        s.append("PREVISÃO DO MODELO\n")
                .append("- Casas atingidas previstas: ").append(p.casas().previsto()).append('\n')
                .append("- Faixa: mínimo ").append(p.casas().minimo())
                .append(" e máximo ").append(p.casas().maximo()).append(" casas\n")
                .append("- Nos testes com eventos passados, o valor real ficou dentro da faixa em ")
                .append(Math.round(100 * p.coberturaFaixa())).append("% dos casos\n")
                .append("- No evento típico, o modelo erra cerca de ")
                .append(Math.round(100 * modelo.validacao().modelo().erroRelativoMediano()))
                .append("% para mais ou para menos\n\n");

        s.append("O QUE PESOU NA ESTIMATIVA\n");
        for (Peso peso : pesosRelevantes(p)) {
            s.append("- ").append(peso.comoLer()).append('\n');
        }
        s.append('\n');

        s.append("EVENTOS PASSADOS MAIS PARECIDOS (do Atlas Digital de Desastres)\n");
        for (EventoParecido e : p.eventosParecidos()) {
            s.append("- ").append(e.data()).append(", ").append(e.municipio()).append("/").append(e.uf())
                    .append(", ").append(e.tipo())
                    .append(": ").append(e.desalojados()).append(" desalojados, ")
                    .append(e.desabrigados()).append(" desabrigados, ")
                    .append(e.casas()).append(" casas atingidas\n");
        }
        s.append('\n');

        s.append("MATERIAIS SUGERIDOS (casas × taxa por casa, taxa vinda de compras reais)\n");
        for (Material m : p.materiais()) {
            s.append("- ").append(m.nome()).append(": ").append(m.previsto())
                    .append(" (faixa de ").append(m.minimo()).append(" a ").append(m.maximo()).append("); taxa de ")
                    .append(String.format(java.util.Locale.of("pt", "BR"), "%.2f", m.taxaPorCasa()))
                    .append(" por casa, mediana de ").append(m.eventosTaxa()).append(" eventos")
                    .append(m.origemTaxa().equals("tipo") ? " do mesmo tipo" : " de todos os tipos (poucos do mesmo tipo)")
                    .append('\n');
        }
        s.append("- Aviso: ").append(TaxasCompras.AVISO).append('\n');
        return s.toString();
    }

    /**
     * Só os pesos que se aplicam a este evento: desalojados, desabrigados, o tipo e a região dele.
     * (Mandar todos os pesos confundiria a explicação com tipos que não têm nada a ver.)
     */
    private List<Peso> pesosRelevantes(RespostaPrevisao p) {
        Set<String> entradas = Set.of("log(1+desalojados)", "log(1+desabrigados)",
                "tipo=" + p.tipo(), "regiao=" + p.regiao());
        List<Peso> relevantes = Peso.listar(modelo.modelo(), modelo.montador()).stream()
                .filter(peso -> entradas.contains(peso.entrada()))
                .toList();
        // Se o evento é da categoria de referência, explicamos que ela é a base de comparação.
        if (p.tipo().equals(MontadorEntradas.TIPOS.get(0)) || p.regiao().equals(MontadorEntradas.REGIOES.get(0))) {
            return Stream.concat(relevantes.stream(),
                    Stream.of(new Peso("referencia", 0,
                            "O modelo usa enxurrada e região Sul como base de comparação para os outros tipos e regiões.")))
                    .toList();
        }
        return relevantes;
    }

    /**
     * Conferência automática: números do texto da IA que não aparecem no prompt.
     * Pontos e vírgulas são ignorados na comparação ("1.874" e "1874" contam como iguais).
     */
    static List<String> numerosForaDoPrompt(String texto, String prompt) {
        Set<String> doPrompt = new LinkedHashSet<>();
        Matcher m = NUMERO.matcher(prompt);
        while (m.find()) {
            doPrompt.add(soDigitos(m.group()));
        }
        Set<String> fora = new LinkedHashSet<>();
        Matcher t = NUMERO.matcher(texto);
        while (t.find()) {
            if (!doPrompt.contains(soDigitos(t.group()))) {
                fora.add(t.group());
            }
        }
        return List.copyOf(fora);
    }

    private static String soDigitos(String numero) {
        return numero.replace(".", "").replace(",", "");
    }
}

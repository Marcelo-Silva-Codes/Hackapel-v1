package br.com.hackapel.previsao;

import br.com.hackapel.dados.Estatistica;
import br.com.hackapel.dados.Evento;
import br.com.hackapel.dados.LeitorEventos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Treina o modelo quando a aplicação sobe e guarda o resultado para as previsões.
 *
 * São dois treinos com papéis diferentes:
 *   - a validação cruzada (5 modelos, cada um sem um grupo) serve só para MEDIR o erro;
 *   - o modelo final usa TODOS os eventos e é o que faz as previsões. Ele tende a ser um
 *     pouco melhor que os 5 da validação, porque viu 25% a mais de dados; então o erro
 *     medido é uma estimativa conservadora.
 *
 * @Service = o Spring cria um único objeto desta classe; o treino acontece uma vez só.
 */
@Service
public class ModeloPrevisao {

    private static final Logger log = LoggerFactory.getLogger(ModeloPrevisao.class);

    /** Número de grupos da validação cruzada. */
    public static final int PARTES = 5;
    /** Semente do embaralhamento: fixa para a validação dar sempre o mesmo resultado. */
    public static final long SEMENTE = 42L;

    private final List<Evento> eventos;
    private final MontadorEntradas montador = new MontadorEntradas();
    private final ModeloLinear modelo;
    private final ValidacaoCruzada.Resultado validacao;
    private final double quantil10Log;
    private final double quantil90Log;

    public ModeloPrevisao(LeitorEventos leitor) {
        this.eventos = leitor.todos();
        long inicio = System.currentTimeMillis();

        this.validacao = ValidacaoCruzada.validar(eventos, montador, PARTES, SEMENTE);
        this.modelo = treinarComTodos();

        // Quantis da faixa das previsões novas: vêm dos erros da validação (eventos fora do treino),
        // que representam bem o erro que o modelo comete num evento que nunca viu.
        this.quantil10Log = Estatistica.quantil(validacao.residuosLog(), Faixa.QUANTIL_INFERIOR);
        this.quantil90Log = Estatistica.quantil(validacao.residuosLog(), Faixa.QUANTIL_SUPERIOR);

        log.info("Modelo treinado com {} eventos em {} ms. Validação {}-fold: R² log = {}, erro relativo mediano = {} (mediana: {}), cobertura da faixa = {}",
                eventos.size(), System.currentTimeMillis() - inicio, PARTES,
                String.format("%.3f", validacao.modelo().r2Log()),
                String.format("%.1f%%", 100 * validacao.modelo().erroRelativoMediano()),
                String.format("%.1f%%", 100 * validacao.chuteMediana().erroRelativoMediano()),
                String.format("%.1f%%", 100 * validacao.coberturaFaixa()));
    }

    /** Previsão com faixa para um vetor de entradas já montado. */
    public Faixa prever(double[] entradas) {
        return Faixa.de(modelo.prever(entradas), quantil10Log, quantil90Log);
    }

    public double quantil10Log() {
        return quantil10Log;
    }

    public double quantil90Log() {
        return quantil90Log;
    }

    private ModeloLinear treinarComTodos() {
        double[][] x = new double[eventos.size()][];
        double[] y = new double[eventos.size()];
        for (int i = 0; i < eventos.size(); i++) {
            x[i] = montador.vetor(eventos.get(i));
            y[i] = Math.log1p(eventos.get(i).casas());   // alvo: log(1 + casas)
        }
        return ModeloLinear.treinar(x, y);
    }

    public List<Evento> eventos() {
        return eventos;
    }

    public MontadorEntradas montador() {
        return montador;
    }

    public ModeloLinear modelo() {
        return modelo;
    }

    public ValidacaoCruzada.Resultado validacao() {
        return validacao;
    }
}

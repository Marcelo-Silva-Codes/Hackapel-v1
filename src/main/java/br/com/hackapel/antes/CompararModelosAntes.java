package br.com.hackapel.antes;

import br.com.hackapel.dados.Estatistica;
import br.com.hackapel.dados.Evento;
import br.com.hackapel.dados.LeitorEventos;
import br.com.hackapel.previsao.Faixa;
import br.com.hackapel.previsao.MetricasValidacao;
import br.com.hackapel.previsao.ValidacaoCruzada;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

/**
 * EXPERIMENTO (não faz parte da API): compara o Gradient Boosting "antes do evento" sem e com clima,
 * nos mesmos eventos de dados/gerados/eventos_com_clima.csv, com duas validações:
 *
 *   1. 5-fold com semente 42: cada evento é previsto por um modelo que não o viu;
 *   2. temporal: treina com eventos até 2021 e testa em 2022–2025. É a mais realista: o modelo
 *      só conhece o passado, como no uso de verdade.
 *
 * Faixa de 80%: quantis de 10% e 90% dos resíduos (real − previsto, em log). Para não usar resíduos
 * otimistas, eles vêm de um 5-fold feito DENTRO do conjunto de treino (o Gradient Boosting se ajusta
 * bem aos dados que viu, então o erro no próprio treino seria pequeno demais).
 * Duas versões da faixa: quantis globais e quantis por tipo de evento (tipo com menos de 100
 * resíduos usa os globais).
 *
 * Como rodar (na raiz do projeto):
 *   .\mvnw.cmd -q compile exec:java "-Dexec.mainClass=br.com.hackapel.antes.CompararModelosAntes"
 */
public final class CompararModelosAntes {

    static final int PARTES = 5;
    static final long SEMENTE = 42L;
    static final int ULTIMO_ANO_TREINO = 2021;
    static final int MIN_EVENTOS_QUANTIL_TIPO = 100;

    private static final Locale BR = Locale.of("pt", "BR");

    private CompararModelosAntes() {
    }

    /** Previsões de um conjunto de teste, com as duas versões da faixa. */
    record Resultado(List<Integer> indices, double[] previstoLog, Faixa[] faixaGlobal, Faixa[] faixaTipo,
                     double[] medianaLog) {
    }

    public static void main(String[] args) {
        List<Evento> base = LeitorEventos.ler(Path.of("dados/gerados/eventos_brasil_com_danos.csv"));
        List<EventoClima> eventos = LeitorEventosClima.ler(Path.of("dados/gerados/eventos_com_clima.csv"));
        HistoricoMunicipio historico = new HistoricoMunicipio(base);

        int n = eventos.size();
        double[] yLog = new double[n];
        String[] tipos = new String[n];
        List<HistoricoMunicipio.Historico> hist = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            EventoClima e = eventos.get(i);
            yLog[i] = Math.log1p(e.casas());
            tipos[i] = e.tipo();
            hist.add(historico.antesDe(e.codIbge(), e.data()));
        }
        long comHistorico = hist.stream().filter(HistoricoMunicipio.Historico::temHistorico).count();
        System.out.printf(BR, "Eventos com clima: %d (%d com histórico anterior no município)%n%n", n, comHistorico);

        // Divisões das duas validações (iguais para os dois modelos).
        List<List<Integer>> grupos = grupos(n, PARTES, SEMENTE);
        List<Integer> treinoTemporal = new ArrayList<>();
        List<Integer> testeTemporal = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            (eventos.get(i).data().getYear() <= ULTIMO_ANO_TREINO ? treinoTemporal : testeTemporal).add(i);
        }
        System.out.printf(BR, "Temporal: treino até %d = %d eventos; teste 2022–2025 = %d eventos%n%n",
                ULTIMO_ANO_TREINO, treinoTemporal.size(), testeTemporal.size());

        Map<String, Map<String, Resultado>> todos = new LinkedHashMap<>();
        ModeloAntes modeloFinal = null;
        MontadorEntradasAntes montadorFinal = null;
        for (boolean comClima : new boolean[]{false, true}) {
            MontadorEntradasAntes montador = new MontadorEntradasAntes(comClima);
            double[][] x = new double[n][];
            for (int i = 0; i < n; i++) {
                x[i] = montador.vetor(eventos.get(i), hist.get(i));
            }
            String nome = comClima ? "GB com clima" : "GB sem clima";
            Map<String, Resultado> porValidacao = new LinkedHashMap<>();

            // 5-fold: junta as previsões de cada grupo de teste.
            Resultado kfold = vazio(n);
            for (List<Integer> teste : grupos) {
                List<Integer> treino = complemento(n, teste);
                copiar(avaliar(montador, x, yLog, tipos, eventos, treino, teste), kfold);
            }
            porValidacao.put("5-fold", kfold);
            porValidacao.put("temporal", avaliar(montador, x, yLog, tipos, eventos, treinoTemporal, testeTemporal));
            todos.put(nome, porValidacao);

            if (comClima) {
                montadorFinal = montador;
                modeloFinal = ModeloAntes.treinar(montador.nomes(), x, yLog);
            }
        }

        imprimirTabelaPrincipal(todos, yLog);
        for (String validacao : List.of("5-fold", "temporal")) {
            imprimirPorTipo(todos.get("GB com clima").get(validacao), validacao, yLog, tipos);
        }
        System.out.println("\nImportância das entradas (GB com clima, todos os eventos; nº de divisões nas árvores):");
        modeloFinal.importancias(montadorFinal.nomes().size()).forEach(s -> System.out.println("  " + s));
    }

    /** Treina com 'treino', mede os resíduos com um 5-fold interno e prevê 'teste'. */
    static Resultado avaliar(MontadorEntradasAntes montador, double[][] x, double[] yLog, String[] tipos,
                             List<EventoClima> eventos, List<Integer> treino, List<Integer> teste) {
        ModeloAntes modelo = treinar(montador, x, yLog, treino);

        // Resíduos honestos do treino: 5-fold DENTRO do treino.
        double[] residuos = new double[treino.size()];
        String[] tiposResiduos = new String[treino.size()];
        List<List<Integer>> internos = grupos(treino.size(), PARTES, SEMENTE);
        for (List<Integer> posTeste : internos) {
            List<Integer> idxTeste = posTeste.stream().map(treino::get).toList();
            List<Integer> idxTreino = complemento(treino.size(), posTeste).stream().map(treino::get).toList();
            ModeloAntes interno = treinar(montador, x, yLog, idxTreino);
            for (int k = 0; k < posTeste.size(); k++) {
                int i = idxTeste.get(k);
                residuos[posTeste.get(k)] = yLog[i] - interno.preverLog(x[i]);
                tiposResiduos[posTeste.get(k)] = tipos[i];
            }
        }
        double q10 = Estatistica.quantil(residuos, Faixa.QUANTIL_INFERIOR);
        double q90 = Estatistica.quantil(residuos, Faixa.QUANTIL_SUPERIOR);
        Map<String, double[]> quantisTipo = quantisPorTipo(residuos, tiposResiduos);

        double[] casasTreino = treino.stream().mapToDouble(i -> eventos.get(i).casas()).toArray();
        double medianaLog = Math.log1p(Estatistica.mediana(casasTreino));

        Resultado r = new Resultado(new ArrayList<>(teste), new double[teste.size()], new Faixa[teste.size()],
                new Faixa[teste.size()], new double[teste.size()]);
        for (int k = 0; k < teste.size(); k++) {
            int i = teste.get(k);
            double p = modelo.preverLog(x[i]);
            r.previstoLog()[k] = p;
            r.faixaGlobal()[k] = Faixa.de(p, q10, q90);
            double[] qt = quantisTipo.getOrDefault(tipos[i], new double[]{q10, q90});
            r.faixaTipo()[k] = Faixa.de(p, qt[0], qt[1]);
            r.medianaLog()[k] = medianaLog;
        }
        return r;
    }

    /** Quantis de 10% e 90% por tipo, só para tipos com resíduos suficientes. */
    static Map<String, double[]> quantisPorTipo(double[] residuos, String[] tipos) {
        Map<String, List<Double>> agrupados = new HashMap<>();
        for (int i = 0; i < residuos.length; i++) {
            agrupados.computeIfAbsent(tipos[i], t -> new ArrayList<>()).add(residuos[i]);
        }
        Map<String, double[]> quantis = new HashMap<>();
        agrupados.forEach((tipo, lista) -> {
            if (lista.size() >= MIN_EVENTOS_QUANTIL_TIPO) {
                double[] v = lista.stream().mapToDouble(Double::doubleValue).toArray();
                quantis.put(tipo, new double[]{Estatistica.quantil(v, Faixa.QUANTIL_INFERIOR),
                        Estatistica.quantil(v, Faixa.QUANTIL_SUPERIOR)});
            }
        });
        return quantis;
    }

    private static ModeloAntes treinar(MontadorEntradasAntes montador, double[][] x, double[] yLog, List<Integer> idx) {
        double[][] xt = new double[idx.size()][];
        double[] yt = new double[idx.size()];
        for (int k = 0; k < idx.size(); k++) {
            xt[k] = x[idx.get(k)];
            yt[k] = yLog[idx.get(k)];
        }
        return ModeloAntes.treinar(montador.nomes(), xt, yt);
    }

    /** Embaralha 0..n-1 com semente fixa e reparte em 'partes' grupos (posição % partes). */
    static List<List<Integer>> grupos(int n, int partes, long semente) {
        List<Integer> ordem = todosIndices(n);
        Collections.shuffle(ordem, new Random(semente));
        List<List<Integer>> grupos = new ArrayList<>();
        for (int g = 0; g < partes; g++) {
            grupos.add(new ArrayList<>());
        }
        for (int p = 0; p < n; p++) {
            grupos.get(p % partes).add(ordem.get(p));
        }
        return grupos;
    }

    private static List<Integer> todosIndices(int n) {
        List<Integer> l = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            l.add(i);
        }
        return l;
    }

    private static List<Integer> complemento(int n, List<Integer> excluir) {
        boolean[] fora = new boolean[n];
        excluir.forEach(i -> fora[i] = true);
        List<Integer> l = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            if (!fora[i]) {
                l.add(i);
            }
        }
        return l;
    }

    /** Resultado do 5-fold indexado pelo índice do evento (cada evento aparece em um grupo de teste). */
    private static Resultado vazio(int n) {
        return new Resultado(todosIndices(n), new double[n], new Faixa[n], new Faixa[n], new double[n]);
    }

    private static void copiar(Resultado parcial, Resultado total) {
        for (int k = 0; k < parcial.indices().size(); k++) {
            int i = parcial.indices().get(k);
            total.previstoLog()[i] = parcial.previstoLog()[k];
            total.faixaGlobal()[i] = parcial.faixaGlobal()[k];
            total.faixaTipo()[i] = parcial.faixaTipo()[k];
            total.medianaLog()[i] = parcial.medianaLog()[k];
        }
    }

    // ---------- impressão ----------

    private static void imprimirTabelaPrincipal(Map<String, Map<String, Resultado>> todos, double[] yLog) {
        System.out.println("| Validação | Modelo | R² log | Erro relativo mediano | Largura mediana (máx+1)÷(mín+1) | Cobertura |");
        System.out.println("|---|---|---|---|---|---|");
        for (String validacao : List.of("5-fold", "temporal")) {
            Resultado mediana = todos.get("GB sem clima").get(validacao);
            double[] real = realDe(mediana, yLog);
            MetricasValidacao mMed = ValidacaoCruzada.metricas(real, mediana.medianaLog());
            System.out.printf(BR, "| %s | chute da mediana | %.3f | %.1f%% | — | — |%n",
                    validacao, mMed.r2Log(), 100 * mMed.erroRelativoMediano());
            for (var modelo : todos.entrySet()) {
                Resultado r = modelo.getValue().get(validacao);
                MetricasValidacao m = ValidacaoCruzada.metricas(real, r.previstoLog());
                System.out.printf(BR, "| %s | %s (faixa global) | %.3f | %.1f%% | %.1f× | %.1f%% |%n",
                        validacao, modelo.getKey(), m.r2Log(), 100 * m.erroRelativoMediano(),
                        larguraMediana(r.faixaGlobal()), 100 * cobertura(r.faixaGlobal(), real));
                if (modelo.getKey().equals("GB com clima")) {
                    System.out.printf(BR, "| %s | %s (faixa por tipo) | %.3f | %.1f%% | %.1f× | %.1f%% |%n",
                            validacao, modelo.getKey(), m.r2Log(), 100 * m.erroRelativoMediano(),
                            larguraMediana(r.faixaTipo()), 100 * cobertura(r.faixaTipo(), real));
                }
            }
        }
    }

    private static void imprimirPorTipo(Resultado r, String validacao, double[] yLog, String[] tipos) {
        System.out.printf("%nGB com clima, %s — largura e cobertura por tipo:%n", validacao);
        System.out.println("| Tipo | Eventos | Largura global | Cobertura global | Largura por tipo | Cobertura por tipo |");
        System.out.println("|---|---|---|---|---|---|");
        Map<String, List<Integer>> porTipo = new TreeMap<>();
        for (int k = 0; k < r.indices().size(); k++) {
            porTipo.computeIfAbsent(tipos[r.indices().get(k)], t -> new ArrayList<>()).add(k);
        }
        for (var e : porTipo.entrySet()) {
            List<Integer> ks = e.getValue();
            Faixa[] g = ks.stream().map(k -> r.faixaGlobal()[k]).toArray(Faixa[]::new);
            Faixa[] t = ks.stream().map(k -> r.faixaTipo()[k]).toArray(Faixa[]::new);
            double[] real = ks.stream().mapToDouble(k -> yLog[r.indices().get(k)]).toArray();
            System.out.printf(BR, "| %s | %d | %.1f× | %.1f%% | %.1f× | %.1f%% |%n", e.getKey(), ks.size(),
                    larguraMediana(g), 100 * cobertura(g, real), larguraMediana(t), 100 * cobertura(t, real));
        }
    }

    private static double[] realDe(Resultado r, double[] yLog) {
        return r.indices().stream().mapToDouble(i -> yLog[i]).toArray();
    }

    /** Mediana de (máximo + 1) ÷ (mínimo + 1). O "+1" evita dividir por zero quando o mínimo é 0. */
    static double larguraMediana(Faixa[] faixas) {
        double[] l = new double[faixas.length];
        for (int k = 0; k < faixas.length; k++) {
            l[k] = (faixas[k].maximo() + 1.0) / (faixas[k].minimo() + 1.0);
        }
        return Estatistica.mediana(l);
    }

    /** Fração dos eventos cujas casas reais ficaram dentro de [mínimo, máximo]. */
    static double cobertura(Faixa[] faixas, double[] realLog) {
        int dentro = 0;
        for (int k = 0; k < faixas.length; k++) {
            if (faixas[k].contem(Math.round(Math.expm1(realLog[k])))) {
                dentro++;
            }
        }
        return (double) dentro / faixas.length;
    }
}

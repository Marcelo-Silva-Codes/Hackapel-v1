package com.hackapel.api.service;

import com.hackapel.api.dto.*;
import com.hackapel.api.exception.RecursoNaoEncontradoException;
import com.hackapel.api.model.*;
import com.hackapel.api.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class GestaoEstoqueService {

    private final MaterialEstoqueRepository materialRepo;
    private final EventoClimaticoRepository eventoRepo;
    private final AvisoCompraRepository avisoRepo;
    private final IaAlertaService iaAlertaService;

    public GestaoEstoqueService(
            MaterialEstoqueRepository materialRepo,
            EventoClimaticoRepository eventoRepo,
            AvisoCompraRepository avisoRepo,
            IaAlertaService iaAlertaService
    ) {
        this.materialRepo = materialRepo;
        this.eventoRepo = eventoRepo;
        this.avisoRepo = avisoRepo;
        this.iaAlertaService = iaAlertaService;
    }

    @Transactional
    public MaterialEstoque salvarMaterial(MaterialRequest req) {
        MaterialEstoque m = materialRepo.findByNomeIgnoreCase(req.nome().trim())
                .orElseGet(MaterialEstoque::new);
        int anterior = m.getId() == null ? 0 : m.getQuantidadeAtual();
        m.setNome(req.nome().trim().toUpperCase());
        if (req.unidade() != null && !req.unidade().isBlank()) m.setUnidade(req.unidade().trim().toUpperCase());
        if (req.quantidadeAtual() != null) m.setQuantidadeAtual(req.quantidadeAtual());
        if (req.estoqueMinimo() != null) m.setEstoqueMinimo(req.estoqueMinimo());

        MaterialEstoque salvo = materialRepo.save(m);
        atualizarAvisos(salvo, Math.max(0, salvo.getQuantidadeAtual() - anterior));
        return salvo;
    }

    /**
     * Sempre na ordem de cadastro (id). Sem ordem, o PostgreSQL devolve as linhas como estão
     * guardadas, e um material alterado (ex.: +1 no estoque) "pulava" para o fim da tabela do front.
     */
    public List<MaterialEstoque> listarMateriais() {
        return materialRepo.findAll(org.springframework.data.domain.Sort.by("id"));
    }

    @Transactional
    public MaterialEstoque movimentar(Long id, int delta) {
        if (delta == 0) {
            throw new IllegalArgumentException("deltaQuantidade nao pode ser zero.");
        }
        MaterialEstoque m = buscarMaterialPorId(id);
        int novoSaldo = Math.max(0, m.getQuantidadeAtual() + delta);
        m.setQuantidadeAtual(novoSaldo);
        MaterialEstoque salvo = materialRepo.save(m);
        atualizarAvisos(salvo, Math.max(0, delta)); // só entrada (+) abate avisos da previsão
        return salvo;
    }

    /**
     * Mantém os avisos do material em dia depois de qualquer mudança no estoque (cadastro, ajuste,
     * entrada por nota). Antes, os avisos só eram criados: nunca fechavam sozinhos e repetiam a cada
     * mudança. Agora:
     *  - Avisos da previsão (IA_LOCAL): a quantidade que ENTROU é descontada da sugestão, do aviso
     *    mais antigo para o mais novo; quando a sugestão chega a zero, o aviso é resolvido.
     *  - Estoque baixo (ESTOQUE_BAIXO): se saldo <= mínimo, abre um aviso ou atualiza o que já está
     *    aberto (sem duplicar); se o saldo passou do mínimo, o aviso aberto é resolvido.
     * Cada mudança automática fica anotada na mensagem, para o gestor ver o que aconteceu.
     */
    private void atualizarAvisos(MaterialEstoque m, int entrada) {
        List<AvisoCompra> abertos = avisosAbertosDo(m.getNome());

        int restante = entrada;
        for (AvisoCompra a : abertos) {
            if (restante <= 0) break;
            if (!ORIGEM_PREVISAO.equals(a.getOrigem())) continue;
            int sugerida = valor(a.getQuantidadeSugerida());
            int abatido = Math.min(restante, sugerida);
            restante -= abatido;
            int falta = sugerida - abatido;
            a.setQuantidadeSugerida(falta);
            a.setFaixaMinima(Math.max(0, valor(a.getFaixaMinima()) - abatido));
            a.setFaixaMaxima(Math.max(0, valor(a.getFaixaMaxima()) - abatido));
            a.setMensagem(anotar(a.getMensagem(), falta > 0
                    ? "Entrada de " + abatido + " " + m.getUnidade() + ": ainda faltam " + falta + "."
                    : "Entrada de " + abatido + " " + m.getUnidade() + ": compra coberta, aviso resolvido automaticamente."));
            if (falta <= 0) a.setResolvido(true);
            avisoRepo.save(a);
        }

        List<AvisoCompra> baixos = abertos.stream().filter(a -> ORIGEM_ESTOQUE_BAIXO.equals(a.getOrigem())).toList();
        if (m.getQuantidadeAtual() > m.getEstoqueMinimo()) {
            for (AvisoCompra a : baixos) {
                a.setResolvido(true);
                a.setMensagem(anotar(a.getMensagem(), "Saldo " + m.getQuantidadeAtual() + " acima do mínimo "
                        + m.getEstoqueMinimo() + ": aviso resolvido automaticamente."));
                avisoRepo.save(a);
            }
            return;
        }
        int deficit = Math.max(1, (m.getEstoqueMinimo() * 2) - m.getQuantidadeAtual());
        AvisoCompra aviso = baixos.isEmpty() ? new AvisoCompra() : baixos.get(0);
        aviso.setMaterialNome(m.getNome());
        aviso.setQuantidadeSugerida(deficit);
        aviso.setFaixaMinima((int) Math.round(deficit * 0.8));
        aviso.setFaixaMaxima((int) Math.round(deficit * 1.2));
        aviso.setOrigem(ORIGEM_ESTOQUE_BAIXO);
        aviso.setMensagem(iaAlertaService.gerarMensagemAlerta(
                m.getNome(), m.getQuantidadeAtual(), m.getEstoqueMinimo(), deficit
        ));
        avisoRepo.save(aviso);
    }

    static final String ORIGEM_PREVISAO = "IA_LOCAL";
    static final String ORIGEM_ESTOQUE_BAIXO = "ESTOQUE_BAIXO";

    /** Avisos abertos do material, do mais antigo para o mais novo (nome comparado sem acento/espaço). */
    private List<AvisoCompra> avisosAbertosDo(String nomeMaterial) {
        String chave = chave(nomeMaterial);
        List<AvisoCompra> lista = new java.util.ArrayList<>(avisoRepo.findByResolvidoFalseOrderByCriadoEmDesc().stream()
                .filter(a -> chave(a.getMaterialNome()).equals(chave))
                .toList());
        java.util.Collections.reverse(lista);
        return lista;
    }

    /** "Cesta básica", "CESTA BÁSICA" e "CESTA_BASICA" viram a mesma chave. */
    static String chave(String nome) {
        if (nome == null) return "";
        return MapeadorMateriais.semAcento(nome).toUpperCase()
                .replaceAll("[^A-Z0-9]+", "_").replaceAll("^_+|_+$", "");
    }

    private static int valor(Integer i) {
        return i == null ? 0 : i;
    }

    /** Acrescenta uma nota à mensagem do aviso (a coluna guarda até 1.000 caracteres). */
    private static String anotar(String mensagem, String nota) {
        String texto = (mensagem == null || mensagem.isBlank() ? "" : mensagem + " ") + "[" + nota + "]";
        return texto.length() <= 1000 ? texto : texto.substring(texto.length() - 1000);
    }

    /** Material do estoque com o mesmo nome (sem acento/espaço), se existir. */
    public java.util.Optional<MaterialEstoque> buscarPorNomeEquivalente(String nome) {
        String c = chave(nome);
        return materialRepo.findAll().stream().filter(m -> chave(m.getNome()).equals(c)).findFirst();
    }

    public EventoClimatico criarEvento(EventoRequest req) {
        EventoClimatico ev = new EventoClimatico();
        ev.setTipoEvento(req.tipoEvento());
        ev.setVentoMaxKmh(req.ventoMaxKmh());
        ev.setChuvaAcumuladaMm(req.chuvaAcumuladaMm());
        ev.setNivelMaxLagoaM(req.nivelMaxLagoaM());
        ev.setNumeroChamados(req.numeroChamados() != null ? req.numeroChamados() : 0);
        ev.setDadoSimulado(Boolean.TRUE.equals(req.dadoSimulado()));
        return eventoRepo.save(ev);
    }

    public List<EventoClimatico> listarEventos() {
        return eventoRepo.findAll();
    }

    // Porta pronta para receber sugestao/aviso da IA local do seu colega
    public AvisoCompra registrarSugestaoIaLocal(SugestaoIaLocalRequest req) {
        AvisoCompra aviso = new AvisoCompra();
        aviso.setMaterialNome(req.material() != null ? req.material().toUpperCase() : "GERAL");
        aviso.setQuantidadeSugerida(req.quantidadeSugerida());
        aviso.setFaixaMinima(req.faixaMinima());
        aviso.setFaixaMaxima(req.faixaMaxima());
        aviso.setOrigem("IA_LOCAL");
        aviso.setMensagem(req.mensagem() != null ? req.mensagem() : "Sugestao recebida da IA local.");
        return avisoRepo.save(aviso);
    }

    public List<AvisoCompra> listarAvisos(boolean apenasAbertos) {
        return apenasAbertos
                ? avisoRepo.findByResolvidoFalseOrderByCriadoEmDesc()
                : avisoRepo.findAllByOrderByCriadoEmDesc();
    }

    /**
     * "Compra feita": a quantidade sugerida entra no estoque do material e o aviso é resolvido.
     * Antes, o botão só marcava o aviso como resolvido e o saldo não mudava.
     * Aviso já resolvido não soma de novo (clique duplo não duplica a compra). Se o material ainda não
     * existe no estoque, ele é criado com a quantidade comprada (unidade UN, mínimo 0).
     */
    @Transactional
    public AvisoCompra resolverAviso(Long id) {
        AvisoCompra aviso = avisoRepo.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Aviso nao encontrado"));
        if (Boolean.TRUE.equals(aviso.getResolvido())) {
            return aviso;
        }
        int comprada = valor(aviso.getQuantidadeSugerida());

        // O aviso é fechado ANTES de somar ao estoque: assim a entrada não o desconta de novo.
        aviso.setResolvido(true);
        aviso.setMensagem(anotar(aviso.getMensagem(), comprada > 0
                ? "Compra feita: " + comprada + " somados ao estoque."
                : "Compra feita."));
        avisoRepo.save(aviso);

        if (comprada > 0) {
            MaterialEstoque m = buscarPorNomeEquivalente(aviso.getMaterialNome()).orElseGet(() -> {
                MaterialEstoque novo = new MaterialEstoque();
                novo.setNome(aviso.getMaterialNome().trim().toUpperCase());
                novo.setUnidade("UN");
                novo.setQuantidadeAtual(0);
                novo.setEstoqueMinimo(0);
                return novo;
            });
            m.setQuantidadeAtual(m.getQuantidadeAtual() + comprada);
            // Atualiza os outros avisos do material (estoque baixo fecha se o saldo passou do mínimo).
            atualizarAvisos(materialRepo.save(m), comprada);
        }
        return aviso;
    }

    public MaterialEstoque buscarMaterialPorId(Long id) {
        return materialRepo.findById(id)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Material nao encontrado: id=" + id));
    }

    @Transactional
    public MaterialEstoque atualizarMaterial(Long id, MaterialRequest req) {
        MaterialEstoque m = buscarMaterialPorId(id);

        if (req.nome() == null || req.nome().isBlank()) {
            throw new IllegalArgumentException("Nome do material e obrigatorio.");
        }
        if (req.quantidadeAtual() != null && req.quantidadeAtual() < 0) {
            throw new IllegalArgumentException("Quantidade atual nao pode ser negativa.");
        }
        if (req.estoqueMinimo() != null && req.estoqueMinimo() < 0) {
            throw new IllegalArgumentException("Estoque minimo nao pode ser negativo.");
        }

        int anterior = m.getQuantidadeAtual();
        m.setNome(req.nome().trim().toUpperCase());
        if (req.unidade() != null && !req.unidade().isBlank()) {
            m.setUnidade(req.unidade().trim().toUpperCase());
        }
        if (req.quantidadeAtual() != null) {
            m.setQuantidadeAtual(req.quantidadeAtual());
        }
        if (req.estoqueMinimo() != null) {
            m.setEstoqueMinimo(req.estoqueMinimo());
        }

        MaterialEstoque salvo = materialRepo.save(m);
        atualizarAvisos(salvo, Math.max(0, salvo.getQuantidadeAtual() - anterior));
        return salvo;
    }

    @Transactional
    public void excluirMaterial(Long id) {
        MaterialEstoque m = buscarMaterialPorId(id);
        materialRepo.delete(m);
    }

    @Transactional
    public MaterialEstoque darEntradaPorNota(String nome, String unidade, int quantidadeEntrada, int estoqueMinimoSugerido) {
        if (nome == null || nome.isBlank()) {
            throw new IllegalArgumentException("Nome do item na nota e obrigatorio.");
        }

        if (quantidadeEntrada < 0) {
            throw new IllegalArgumentException("Quantidade de entrada da nota nao pode ser negativa.");
        }

        int qtd = Math.max(0, quantidadeEntrada);
        int min = Math.max(0, estoqueMinimoSugerido);
        String un = (unidade != null && !unidade.isBlank()) ? unidade.trim().toUpperCase() : "UNIDADE";

        // Procura pelo nome equivalente ("Cesta básica" = "CESTA_BASICA"), para não duplicar material.
        MaterialEstoque m = buscarPorNomeEquivalente(nome)
                .orElseGet(() -> {
                    MaterialEstoque novo = new MaterialEstoque();
                    novo.setNome(nome.trim().toUpperCase());
                    novo.setUnidade(un);
                    novo.setQuantidadeAtual(0);
                    novo.setEstoqueMinimo(min);
                    return novo;
                });

        // Material que já existe mantém a unidade do estoque: a prévia da nota já converteu a
        // quantidade (ex.: garrafas de 5 L -> litros). Trocar a unidade aqui bagunçaria o saldo.
        if (m.getId() == null) {
            m.setUnidade(un);
        }
        if (m.getId() != null && estoqueMinimoSugerido > 0) {
            m.setEstoqueMinimo(min);
        }
        m.setQuantidadeAtual(m.getQuantidadeAtual() + qtd);

        MaterialEstoque salvo = materialRepo.save(m);
        atualizarAvisos(salvo, qtd);
        return salvo;
    }
    @Transactional
    public EventoClimatico encerrarEvento(Long id) {
        EventoClimatico evento = eventoRepo.findById(id)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Evento climatico nao encontrado: id=" + id));
        evento.setEncerrado(true);
        return eventoRepo.save(evento);
    }

}
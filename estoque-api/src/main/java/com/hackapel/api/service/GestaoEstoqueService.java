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
        m.setNome(req.nome().trim().toUpperCase());
        if (req.unidade() != null && !req.unidade().isBlank()) m.setUnidade(req.unidade().trim().toUpperCase());
        if (req.quantidadeAtual() != null) m.setQuantidadeAtual(req.quantidadeAtual());
        if (req.estoqueMinimo() != null) m.setEstoqueMinimo(req.estoqueMinimo());

        MaterialEstoque salvo = materialRepo.save(m);
        avaliarEstoqueBaixo(salvo);
        return salvo;
    }

    public List<MaterialEstoque> listarMateriais() {
        return materialRepo.findAll();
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
        avaliarEstoqueBaixo(salvo);
        return salvo;
    }

    private void avaliarEstoqueBaixo(MaterialEstoque m) {
        if (m.getQuantidadeAtual() <= m.getEstoqueMinimo()) {
            int deficit = Math.max(1, (m.getEstoqueMinimo() * 2) - m.getQuantidadeAtual());
            int minFaixa = (int) Math.round(deficit * 0.8);
            int maxFaixa = (int) Math.round(deficit * 1.2);

            AvisoCompra aviso = new AvisoCompra();
            aviso.setMaterialNome(m.getNome());
            aviso.setQuantidadeSugerida(deficit);
            aviso.setFaixaMinima(minFaixa);
            aviso.setFaixaMaxima(maxFaixa);
            aviso.setOrigem("ESTOQUE_BAIXO");
            aviso.setMensagem(iaAlertaService.gerarMensagemAlerta(
                    m.getNome(), m.getQuantidadeAtual(), m.getEstoqueMinimo(), deficit
            ));
            avisoRepo.save(aviso);
        }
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

    @Transactional
    public AvisoCompra resolverAviso(Long id) {
        AvisoCompra aviso = avisoRepo.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Aviso nao encontrado"));
        aviso.setResolvido(true);
        return avisoRepo.save(aviso);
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
        avaliarEstoqueBaixo(salvo);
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

        MaterialEstoque m = materialRepo.findByNomeIgnoreCase(nome.trim())
                .orElseGet(() -> {
                    MaterialEstoque novo = new MaterialEstoque();
                    novo.setNome(nome.trim().toUpperCase());
                    novo.setUnidade(un);
                    novo.setQuantidadeAtual(0);
                    novo.setEstoqueMinimo(min);
                    return novo;
                });

        m.setUnidade(un);
        if (m.getId() != null && estoqueMinimoSugerido > 0) {
            m.setEstoqueMinimo(min);
        }
        m.setQuantidadeAtual(m.getQuantidadeAtual() + qtd);

        MaterialEstoque salvo = materialRepo.save(m);
        avaliarEstoqueBaixo(salvo);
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
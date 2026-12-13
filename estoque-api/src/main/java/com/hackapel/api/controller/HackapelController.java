package com.hackapel.api.controller;

import com.hackapel.api.dto.*;
import com.hackapel.api.exception.RecursoNaoEncontradoException;
import com.hackapel.api.model.*;
import com.hackapel.api.service.GestaoEstoqueService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*")
public class HackapelController {

    private final GestaoEstoqueService service;

    public HackapelController(GestaoEstoqueService service) {
        this.service = service;
    }

    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of("status", "ok", "database", "hackapel_db");
    }

    @PostMapping("/materiais")
    @ResponseStatus(HttpStatus.CREATED)
    public MaterialEstoque criarOuAtualizarMaterial(@RequestBody MaterialRequest req) {
        return service.salvarMaterial(req);
    }

    @GetMapping("/materiais")
    public List<MaterialEstoque> listarMateriais() {
        return service.listarMateriais();
    }

    @PatchMapping("/materiais/{id}/movimentar")
    public MaterialEstoque movimentar(@PathVariable Long id, @RequestBody MovimentacaoEstoqueRequest req) {
        return service.movimentar(id, req.deltaQuantidade());
    }

    @GetMapping("/materiais/{id}")
    public MaterialEstoque buscarMaterial(@PathVariable Long id) {
        return service.buscarMaterialPorId(id);
    }

    @PutMapping("/materiais/{id}")
    public MaterialEstoque atualizarMaterial(@PathVariable Long id, @RequestBody MaterialRequest req) {
        return service.atualizarMaterial(id, req);
    }

    @DeleteMapping("/materiais/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void excluirMaterial(@PathVariable Long id) {
        service.excluirMaterial(id);
    }

    @PostMapping("/eventos")
    @ResponseStatus(HttpStatus.CREATED)
    public EventoClimatico criarEvento(@RequestBody EventoRequest req) {
        return service.criarEvento(req);
    }

    @GetMapping("/eventos")
    public List<EventoClimatico> listarEventos() {
        return service.listarEventos();
    }

    @PatchMapping("/eventos/{id}/encerrar")
    public EventoClimatico encerrarEvento(@PathVariable Long id) {
        return service.encerrarEvento(id);
    }

    @PostMapping("/avisos/ia-local")
    @ResponseStatus(HttpStatus.CREATED)
    public AvisoCompra receberIaLocal(@RequestBody SugestaoIaLocalRequest req) {
        return service.registrarSugestaoIaLocal(req);
    }

    @GetMapping("/avisos")
    public List<AvisoCompra> listarAvisos(@RequestParam(defaultValue = "false") boolean apenasAbertos) {
        return service.listarAvisos(apenasAbertos);
    }

    @PatchMapping("/avisos/{id}/resolver")
    public AvisoCompra resolverAviso(@PathVariable Long id) {
        return service.resolverAviso(id);
    }

    @ExceptionHandler(RecursoNaoEncontradoException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public Map<String, String> handleNotFound(RecursoNaoEncontradoException ex) {
        return Map.of("erro", ex.getMessage());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> handleBadRequest(IllegalArgumentException ex) {
        return Map.of("erro", ex.getMessage());
    }
}
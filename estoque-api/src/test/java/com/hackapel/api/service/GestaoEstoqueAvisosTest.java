package com.hackapel.api.service;

import com.hackapel.api.model.AvisoCompra;
import com.hackapel.api.model.MaterialEstoque;
import com.hackapel.api.repository.AvisoCompraRepository;
import com.hackapel.api.repository.EventoClimaticoRepository;
import com.hackapel.api.repository.MaterialEstoqueRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Avisos se atualizam sozinhos quando o estoque muda (sem banco: repositórios simulados). */
class GestaoEstoqueAvisosTest {

    private final MaterialEstoqueRepository materiais = mock(MaterialEstoqueRepository.class);
    private final AvisoCompraRepository avisos = mock(AvisoCompraRepository.class);
    private final IaAlertaService ia = mock(IaAlertaService.class);
    private final GestaoEstoqueService servico =
            new GestaoEstoqueService(materiais, mock(EventoClimaticoRepository.class), avisos, ia);

    private final List<AvisoCompra> guardados = new ArrayList<>();
    private MaterialEstoque cesta;

    @BeforeEach
    void preparar() {
        cesta = new MaterialEstoque();
        // Material já cadastrado (tem id), como no banco. Sem setter de id na entidade: reflexão.
        org.springframework.test.util.ReflectionTestUtils.setField(cesta, "id", 1L);
        cesta.setNome("CESTA_BASICA");
        cesta.setUnidade("UN");
        cesta.setQuantidadeAtual(100);
        cesta.setEstoqueMinimo(50);
        when(materiais.findAll()).thenReturn(List.of(cesta));
        when(materiais.findById(1L)).thenReturn(Optional.of(cesta));
        when(materiais.save(any())).thenAnswer(i -> i.getArgument(0));
        when(avisos.save(any())).thenAnswer(i -> {
            AvisoCompra a = i.getArgument(0);
            if (!guardados.contains(a)) guardados.add(a);
            return a;
        });
        when(avisos.findByResolvidoFalseOrderByCriadoEmDesc()).thenAnswer(i ->
                guardados.stream().filter(a -> !a.getResolvido()).toList().reversed());
        when(ia.gerarMensagemAlerta(anyString(), anyInt(), anyInt(), anyInt())).thenReturn("Estoque baixo.");
    }

    private AvisoCompra avisoDaPrevisao(int quantidade) {
        AvisoCompra a = new AvisoCompra();
        a.setMaterialNome("CESTA_BASICA");
        a.setOrigem("IA_LOCAL");
        a.setQuantidadeSugerida(quantidade);
        a.setFaixaMinima(quantidade / 2);
        a.setFaixaMaxima(quantidade * 2);
        a.setMensagem("Previsão de enchente.");
        guardados.add(a);
        return a;
    }

    @Test
    void entradaPorNotaDescontaDoAvisoDaPrevisao() {
        AvisoCompra a = avisoDaPrevisao(300);
        servico.darEntradaPorNota("Cesta básica", "UN", 200, 0);
        assertThat(cesta.getQuantidadeAtual()).isEqualTo(300);
        assertThat(a.getQuantidadeSugerida()).isEqualTo(100);
        assertThat(a.getResolvido()).isFalse();
        assertThat(a.getMensagem()).contains("Entrada de 200 UN").contains("ainda faltam 100");
    }

    @Test
    void entradaQueCobreAPrevisaoResolveOAviso() {
        AvisoCompra a = avisoDaPrevisao(150);
        servico.darEntradaPorNota("CESTA_BASICA", "UN", 200, 0);
        assertThat(a.getQuantidadeSugerida()).isZero();
        assertThat(a.getResolvido()).isTrue();
    }

    @Test
    void estoqueBaixoNaoDuplicaEFechaQuandoOSaldoSobe() {
        servico.movimentar(1L, -60);                  // 40 <= mínimo 50: abre aviso
        servico.movimentar(1L, -10);                  // 30: atualiza o mesmo aviso, não cria outro
        List<AvisoCompra> baixos = guardados.stream().filter(a -> a.getOrigem().equals("ESTOQUE_BAIXO")).toList();
        assertThat(baixos).hasSize(1);
        assertThat(baixos.get(0).getQuantidadeSugerida()).isEqualTo(70); // 2 × 50 − 30
        servico.movimentar(1L, 40);                   // 70 > 50: resolve
        assertThat(baixos.get(0).getResolvido()).isTrue();
        assertThat(baixos.get(0).getMensagem()).contains("resolvido automaticamente");
    }

    @Test
    void notaNaoTrocaAUnidadeDeMaterialQueJaExiste() {
        cesta.setUnidade("L");
        servico.darEntradaPorNota("CESTA_BASICA", "UN", 10, 0);
        assertThat(cesta.getUnidade()).isEqualTo("L");
    }

    @Test
    void compraFeitaSomaAQuantidadeSugeridaAoEstoque() {
        AvisoCompra a = avisoDaPrevisao(300);
        java.util.Optional<AvisoCompra> achado = java.util.Optional.of(a);
        when(avisos.findById(5L)).thenReturn(achado);
        servico.resolverAviso(5L);
        assertThat(cesta.getQuantidadeAtual()).isEqualTo(400); // 100 + 300
        assertThat(a.getResolvido()).isTrue();
        assertThat(a.getMensagem()).contains("Compra feita: 300");
        // Clique duplo não soma de novo.
        servico.resolverAviso(5L);
        assertThat(cesta.getQuantidadeAtual()).isEqualTo(400);
    }
}

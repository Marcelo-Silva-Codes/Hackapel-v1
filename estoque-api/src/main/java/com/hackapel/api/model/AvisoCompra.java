package com.hackapel.api.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "avisos_compra")
public class AvisoCompra {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String materialNome;

    private Integer quantidadeSugerida;
    private Integer faixaMinima;
    private Integer faixaMaxima;

    @Column(nullable = false)
    private String origem; // ESTOQUE_BAIXO, IA_LOCAL

    @Column(length = 1000)
    private String mensagem;

    private Boolean resolvido = false;
    private LocalDateTime criadoEm = LocalDateTime.now();

    public Long getId() { return id; }
    public String getMaterialNome() { return materialNome; }
    public void setMaterialNome(String materialNome) { this.materialNome = materialNome; }
    public Integer getQuantidadeSugerida() { return quantidadeSugerida; }
    public void setQuantidadeSugerida(Integer quantidadeSugerida) { this.quantidadeSugerida = quantidadeSugerida; }
    public Integer getFaixaMinima() { return faixaMinima; }
    public void setFaixaMinima(Integer faixaMinima) { this.faixaMinima = faixaMinima; }
    public Integer getFaixaMaxima() { return faixaMaxima; }
    public void setFaixaMaxima(Integer faixaMaxima) { this.faixaMaxima = faixaMaxima; }
    public String getOrigem() { return origem; }
    public void setOrigem(String origem) { this.origem = origem; }
    public String getMensagem() { return mensagem; }
    public void setMensagem(String mensagem) { this.mensagem = mensagem; }
    public Boolean getResolvido() { return resolvido; }
    public void setResolvido(Boolean resolvido) { this.resolvido = resolvido; }
    public LocalDateTime getCriadoEm() { return criadoEm; }
}
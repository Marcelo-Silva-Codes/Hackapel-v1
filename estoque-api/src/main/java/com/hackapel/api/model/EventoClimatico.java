package com.hackapel.api.model;

import jakarta.persistence.*;
import java.time.LocalDate;

@Entity
@Table(name = "eventos_climaticos")
public class EventoClimatico {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String tipoEvento; // enchente, vendaval, granizo, chuva_intensa...

    private LocalDate dataEvento = LocalDate.now();
    private Double ventoMaxKmh;
    private Double chuvaAcumuladaMm;
    private Double nivelMaxLagoaM;
    private Integer numeroChamados = 0;
    private Boolean dadoSimulado = false;
    private Boolean encerrado = false;

    public Long getId() { return id; }
    public String getTipoEvento() { return tipoEvento; }
    public void setTipoEvento(String tipoEvento) { this.tipoEvento = tipoEvento; }
    public LocalDate getDataEvento() { return dataEvento; }
    public void setDataEvento(LocalDate dataEvento) { this.dataEvento = dataEvento; }
    public Double getVentoMaxKmh() { return ventoMaxKmh; }
    public void setVentoMaxKmh(Double ventoMaxKmh) { this.ventoMaxKmh = ventoMaxKmh; }
    public Double getChuvaAcumuladaMm() { return chuvaAcumuladaMm; }
    public void setChuvaAcumuladaMm(Double chuvaAcumuladaMm) { this.chuvaAcumuladaMm = chuvaAcumuladaMm; }
    public Double getNivelMaxLagoaM() { return nivelMaxLagoaM; }
    public void setNivelMaxLagoaM(Double nivelMaxLagoaM) { this.nivelMaxLagoaM = nivelMaxLagoaM; }
    public Integer getNumeroChamados() { return numeroChamados; }
    public void setNumeroChamados(Integer numeroChamados) { this.numeroChamados = numeroChamados; }
    public Boolean getDadoSimulado() { return dadoSimulado; }
    public void setDadoSimulado(Boolean dadoSimulado) { this.dadoSimulado = dadoSimulado; }
    public Boolean getEncerrado() { return encerrado; }
    public void setEncerrado(Boolean encerrado) { this.encerrado = encerrado; }
}
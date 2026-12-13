package com.hackapel.api.repository;

import com.hackapel.api.model.AvisoCompra;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface AvisoCompraRepository extends JpaRepository<AvisoCompra, Long> {
    List<AvisoCompra> findByResolvidoFalseOrderByCriadoEmDesc();
    List<AvisoCompra> findAllByOrderByCriadoEmDesc();
}
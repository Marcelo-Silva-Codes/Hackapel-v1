package com.hackapel.api.repository;

import com.hackapel.api.model.MaterialEstoque;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface MaterialEstoqueRepository extends JpaRepository<MaterialEstoque, Long> {
    Optional<MaterialEstoque> findByNomeIgnoreCase(String nome);
}
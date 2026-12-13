package com.hackapel.api.repository;

import com.hackapel.api.model.EventoClimatico;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EventoClimaticoRepository extends JpaRepository<EventoClimatico, Long> {
}
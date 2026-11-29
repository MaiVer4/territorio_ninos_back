package com.software.territoriodeninos.repository;

import com.software.territoriodeninos.entity.ReservaAlquiler;
import com.software.territoriodeninos.util.EstadoReservaAlquiler;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ReservaAlquilerRepository extends JpaRepository<ReservaAlquiler, Long> {

    @EntityGraph(attributePaths = {"items"})
    List<ReservaAlquiler> findAllByOrderByFechaCreacionDesc();

    @EntityGraph(attributePaths = {"items"})
    Page<ReservaAlquiler> findAllByOrderByFechaCreacionDesc(Pageable pageable);

    @EntityGraph(attributePaths = {"items"})
    List<ReservaAlquiler> findByEstadoOrderByFechaCreacionDesc(EstadoReservaAlquiler estado);

    @EntityGraph(attributePaths = {"items"})
    Page<ReservaAlquiler> findByEstadoOrderByFechaCreacionDesc(EstadoReservaAlquiler estado, Pageable pageable);

    @EntityGraph(attributePaths = {"items"})
    Optional<ReservaAlquiler> findByIdempotencyKey(String idempotencyKey);

    @EntityGraph(attributePaths = {"items"})
    Optional<ReservaAlquiler> findByCodigoReservaIgnoreCaseAndDocumentoCliente(String codigoReserva, String documentoCliente);

    @EntityGraph(attributePaths = {"items"})
    Optional<ReservaAlquiler> findWithItemsById(Long id);

    boolean existsByCodigoReserva(String codigoReserva);
}

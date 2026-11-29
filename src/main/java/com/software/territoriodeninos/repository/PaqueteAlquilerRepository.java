package com.software.territoriodeninos.repository;

import com.software.territoriodeninos.entity.PaqueteAlquiler;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PaqueteAlquilerRepository extends JpaRepository<PaqueteAlquiler, Long> {
    List<PaqueteAlquiler> findByActivoTrueOrderByOrdenVisualAscIdAsc();
    List<PaqueteAlquiler> findAllByOrderByOrdenVisualAscIdAsc();
    Optional<PaqueteAlquiler> findByCodigoIgnoreCase(String codigo);
    boolean existsByCodigoIgnoreCase(String codigo);
}

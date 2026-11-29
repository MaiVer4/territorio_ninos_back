package com.software.territoriodeninos.repository;

import com.software.territoriodeninos.entity.PaqueteAlquiler;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface PaqueteAlquilerRepository extends JpaRepository<PaqueteAlquiler, Long> {
    List<PaqueteAlquiler> findByActivoTrueOrderByOrdenVisualAscIdAsc();
    List<PaqueteAlquiler> findAllByOrderByOrdenVisualAscIdAsc();
    Page<PaqueteAlquiler> findAllByOrderByOrdenVisualAscIdAsc(Pageable pageable);
    boolean existsByCodigoIgnoreCase(String codigo);
}

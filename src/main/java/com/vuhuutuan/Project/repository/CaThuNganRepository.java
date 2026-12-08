package com.vuhuutuan.Project.repository;

import com.vuhuutuan.Project.model.CaThuNgan;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.Optional;

public interface CaThuNganRepository extends JpaRepository<CaThuNgan, Long> {
    Optional<CaThuNgan> findFirstByCashierIdAndClosedAtIsNullOrderByOpenedAtDesc(Long cashierId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<CaThuNgan> findFirstLockedByCashierIdAndClosedAtIsNullOrderByOpenedAtDesc(Long cashierId);

    Optional<CaThuNgan> findFirstByCashierIdAndClosedAtIsNotNullOrderByClosedAtDesc(Long cashierId);

    Page<CaThuNgan> findAllByOrderByOpenedAtDesc(Pageable pageable);

    Page<CaThuNgan> findByCashierIdOrderByOpenedAtDesc(Long cashierId, Pageable pageable);
}

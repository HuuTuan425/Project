package com.vuhuutuan.Project.repository;

import com.vuhuutuan.Project.model.KhuyenMai;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface KhuyenMaiRepository extends JpaRepository<KhuyenMai, Long> {
    List<KhuyenMai> findAllByOrderByActiveDescCreatedAtDesc();

    List<KhuyenMai> findByActiveTrue();

    Optional<KhuyenMai> findByCodeIgnoreCase(String code);

    boolean existsByCodeIgnoreCase(String code);

    boolean existsByCodeIgnoreCaseAndIdNot(String code, Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select k from KhuyenMai k where k.id = :id")
    Optional<KhuyenMai> findByIdForUpdate(@Param("id") Long id);
}

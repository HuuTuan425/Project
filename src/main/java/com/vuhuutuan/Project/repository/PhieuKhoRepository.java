package com.vuhuutuan.Project.repository;

import com.vuhuutuan.Project.model.PhieuKho;
import com.vuhuutuan.Project.model.StockDocumentType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface PhieuKhoRepository extends JpaRepository<PhieuKho, Long> {
    List<PhieuKho> findAllByOrderByCreatedAtDescIdDesc();

    List<PhieuKho> findByTypeOrderByCreatedAtDescIdDesc(StockDocumentType type);
}

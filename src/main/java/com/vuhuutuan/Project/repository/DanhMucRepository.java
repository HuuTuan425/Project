package com.vuhuutuan.Project.repository;

import com.vuhuutuan.Project.model.DanhMuc;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface DanhMucRepository extends JpaRepository<DanhMuc, Long> {
    List<DanhMuc> findAllByOrderByTenDanhMucAsc();

    boolean existsByTenDanhMucIgnoreCase(String tenDanhMuc);

    boolean existsByTenDanhMucIgnoreCaseAndMaDanhMucNot(String tenDanhMuc, Long maDanhMuc);
}

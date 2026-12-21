package com.vuhuutuan.Project.repository;

import com.vuhuutuan.Project.model.AnhMatHang;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.List;

public interface AnhMatHangRepository extends JpaRepository<AnhMatHang, Long> {
    interface Version {
        Long getProductId();

        LocalDateTime getUpdatedAt();
    }

    /** Mặt hàng nào có ảnh, không tải dữ liệu ảnh. */
    @Query("select a.productId as productId, a.updatedAt as updatedAt from AnhMatHang a")
    List<Version> findVersions();
}

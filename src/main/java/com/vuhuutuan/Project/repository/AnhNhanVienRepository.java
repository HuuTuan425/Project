package com.vuhuutuan.Project.repository;

import com.vuhuutuan.Project.model.AnhNhanVien;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.List;

public interface AnhNhanVienRepository extends JpaRepository<AnhNhanVien, Long> {
    interface Version {
        Long getUserId();

        LocalDateTime getUpdatedAt();
    }

    /** Nhân viên nào có ảnh, không tải dữ liệu ảnh. */
    @Query("select a.userId as userId, a.updatedAt as updatedAt from AnhNhanVien a")
    List<Version> findVersions();
}

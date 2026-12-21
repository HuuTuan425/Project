package com.vuhuutuan.Project.repository;

import com.vuhuutuan.Project.model.HoaDonTam;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface HoaDonTamRepository extends JpaRepository<HoaDonTam, Long> {
    List<HoaDonTam> findTop100ByOrderByCreatedAtAsc();

    /** Trả về 1 nếu xóa được; 0 nếu quầy khác đã lấy mất. */
    @Modifying
    @Query("delete from HoaDonTam h where h.id = :id")
    int removeById(@Param("id") Long id);
}

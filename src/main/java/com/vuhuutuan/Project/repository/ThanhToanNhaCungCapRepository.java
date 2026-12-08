package com.vuhuutuan.Project.repository;

import com.vuhuutuan.Project.model.ThanhToanNhaCungCap;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface ThanhToanNhaCungCapRepository extends JpaRepository<ThanhToanNhaCungCap, Long> {
    List<ThanhToanNhaCungCap> findBySupplierIdOrderByPaidAtDesc(Long supplierId);

    /** Tổng đã trả theo nhà cung cấp: {mã nhà cung cấp, tổng tiền, lần trả gần nhất}. */
    @Query("select t.supplier.id, sum(t.amount), max(t.paidAt) from ThanhToanNhaCungCap t group by t.supplier.id")
    List<Object[]> sumPaidBySupplier();
}

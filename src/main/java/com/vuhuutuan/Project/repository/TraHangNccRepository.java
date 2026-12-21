package com.vuhuutuan.Project.repository;

import com.vuhuutuan.Project.model.ProductBatch;
import com.vuhuutuan.Project.model.TraHangNcc;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface TraHangNccRepository extends JpaRepository<TraHangNcc, Long> {
    @Query(value = "select t from TraHangNcc t join fetch t.supplier join fetch t.createdBy order by t.id desc",
            countQuery = "select count(t) from TraHangNcc t")
    Page<TraHangNcc> history(Pageable pageable);

    @Query("select t from TraHangNcc t join fetch t.createdBy where t.supplier.id = :supplierId order by t.id desc")
    List<TraHangNcc> findBySupplier(@Param("supplierId") Long supplierId);

    @Query("""
            select distinct t from TraHangNcc t join fetch t.supplier join fetch t.createdBy
            join fetch t.lines l join fetch l.product join fetch l.batch where t.id = :id
            """)
    Optional<TraHangNcc> findDetail(@Param("id") Long id);

    /** {mã nhà cung cấp, tổng giá trị hàng đã trả lại}. */
    @Query("select t.supplier.id, sum(t.total) from TraHangNcc t group by t.supplier.id")
    List<Object[]> sumBySupplier();

    /** Các lô còn hàng đã nhập từ nhà cung cấp này. */
    @Query("""
            select b from ProductBatch b join fetch b.product p join fetch b.purchaseOrder o
            where o.supplier.id = :supplierId and b.remainingQuantity > 0
            order by p.tenMatHang, b.id
            """)
    List<ProductBatch> findReturnableBatches(@Param("supplierId") Long supplierId);

    /** {mã lô, mã mặt hàng, mã nhà cung cấp}: chỉ lấy mã, chưa nạp lô, để lúc khóa đọc được số lượng mới nhất. */
    @Query("""
            select b.id, b.product.maMatHang, b.purchaseOrder.supplier.id from ProductBatch b where b.id in :batchIds
            """)
    List<Object[]> findBatchOwners(@Param("batchIds") Collection<Long> batchIds);
}

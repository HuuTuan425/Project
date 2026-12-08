package com.vuhuutuan.Project.repository;

import com.vuhuutuan.Project.model.MatHang;
import com.vuhuutuan.Project.model.PurchaseOrderLine;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PurchaseOrderLineRepository extends JpaRepository<PurchaseOrderLine, Long> {
    boolean existsByProduct(MatHang product);

    /** Giá trị hàng đã thực nhận theo nhà cung cấp (số phải trả): {mã nhà cung cấp, tổng tiền}. */
    @org.springframework.data.jpa.repository.Query("""
            select l.purchaseOrder.supplier.id, sum(l.receivedQuantity * l.unitCost) from PurchaseOrderLine l
            where l.receivedQuantity > 0
            group by l.purchaseOrder.supplier.id
            """)
    java.util.List<Object[]> sumReceivedValueBySupplier();

    /** Giá trị đã nhận của từng phiếu nhập của một nhà cung cấp: {mã phiếu, ngày nhận, tổng tiền}. */
    @org.springframework.data.jpa.repository.Query("""
            select l.purchaseOrder.id, l.purchaseOrder.receivedAt, sum(l.receivedQuantity * l.unitCost)
            from PurchaseOrderLine l
            where l.purchaseOrder.supplier.id = :supplierId and l.receivedQuantity > 0
            group by l.purchaseOrder.id, l.purchaseOrder.receivedAt
            order by l.purchaseOrder.id desc
            """)
    java.util.List<Object[]> receivedValueByOrder(
            @org.springframework.data.repository.query.Param("supplierId") Long supplierId);
}

package com.vuhuutuan.Project.repository;

import com.vuhuutuan.Project.model.PaymentMethod;
import com.vuhuutuan.Project.model.ThuNoKhach;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface ThuNoKhachRepository extends JpaRepository<ThuNoKhach, Long> {
    @Query("select t from ThuNoKhach t join fetch t.createdBy left join fetch t.voidedBy "
            + "where t.customer.maKhachHang = :customerId order by t.paidAt desc, t.id desc")
    List<ThuNoKhach> findByCustomer(@Param("customerId") Long customerId);

    /** Hóa đơn có ghi nợ, chưa hủy: {mã khách, mã hóa đơn, thời gian, tiền nợ}, cũ trước. customerId = null: mọi khách. */
    @Query("""
            select h.khachHang.maKhachHang, h.maHoaDon, h.thoiGianThanhToan, h.tienNo from HoaDon h
            where h.cancelled = false and h.tienNo > 0
            and (:customerId is null or h.khachHang.maKhachHang = :customerId)
            order by h.thoiGianThanhToan, h.maHoaDon
            """)
    List<Object[]> findDebtInvoices(@Param("customerId") Long customerId);

    /** Nợ đã trừ bằng hàng khách trả lại: {mã hóa đơn, tổng}. */
    @Query("""
            select t.invoice.maHoaDon, sum(t.truNo) from TraHang t
            where t.truNo > 0 and (:customerId is null or t.invoice.khachHang.maKhachHang = :customerId)
            group by t.invoice.maHoaDon
            """)
    List<Object[]> sumOffsetsByInvoice(@Param("customerId") Long customerId);

    /** Tiền đã thu, bỏ phiếu hủy: {mã khách, tổng, lần thu gần nhất}. */
    @Query("""
            select t.customer.maKhachHang, sum(t.amount), max(t.paidAt) from ThuNoKhach t
            where t.voidedAt is null and (:customerId is null or t.customer.maKhachHang = :customerId)
            group by t.customer.maKhachHang
            """)
    List<Object[]> sumPaidByCustomer(@Param("customerId") Long customerId);

    /** Chốt ca: {phương thức, tổng} một người thu trong ca. Phiếu hủy sau khi chốt ca vẫn tính để biên bản cũ không đổi. */
    @Query("""
            select t.method, sum(t.amount) from ThuNoKhach t
            where t.createdBy.id = :userId and t.paidAt >= :fromTime and t.paidAt < :untilTime
            and (t.voidedAt is null or t.voidedAt >= :untilTime)
            group by t.method
            """)
    List<Object[]> sumByUserAndMethod(@Param("userId") Long userId, @Param("fromTime") LocalDateTime fromTime,
                                      @Param("untilTime") LocalDateTime untilTime);
}

package com.vuhuutuan.Project.repository;

import com.vuhuutuan.Project.model.HoaDon;
import com.vuhuutuan.Project.model.PaymentMethod;
import com.vuhuutuan.Project.model.TraHang;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface TraHangRepository extends JpaRepository<TraHang, Long> {
    List<TraHang> findByInvoiceOrderByCreatedAtDesc(HoaDon invoice);

    boolean existsByInvoice(HoaDon invoice);

    java.util.Optional<TraHang> findFirstByExchangeInvoice(HoaDon invoice);

    @Query("select distinct t.invoice.maHoaDon from TraHang t")
    List<Long> findInvoiceIdsWithReturns();

    /** Tiền hoàn theo thuế suất của hàng trả lại: {thuế suất, tổng tiền hoàn}. */
    @Query("""
            select l.invoiceLine.thueSuat, sum(l.refundAmount) from ChiTietTraHang l
            where l.traHang.createdAt >= :fromTime and l.traHang.createdAt < :untilTime
            group by l.invoiceLine.thueSuat
            """)
    List<Object[]> sumRefundsByVatRate(@Param("fromTime") LocalDateTime fromTime,
                                       @Param("untilTime") LocalDateTime untilTime);

    Page<TraHang> findAllByOrderByCreatedAtDesc(Pageable pageable);

    Page<TraHang> findByCreatedByIdOrderByCreatedAtDesc(Long userId, Pageable pageable);

    /** Số lượng đã trả của từng dòng hóa đơn: {mã dòng hóa đơn, tổng số lượng}. */
    @Query("""
            select l.invoiceLine.id, sum(l.quantity) from ChiTietTraHang l
            where l.traHang.invoice.maHoaDon = :invoiceId
            group by l.invoiceLine.id
            """)
    List<Object[]> sumReturnedByInvoiceLine(@Param("invoiceId") Long invoiceId);

    @Query("select coalesce(sum(t.pointsRevoked), 0) from TraHang t where t.invoice.maHoaDon = :invoiceId")
    long sumPointsRevoked(@Param("invoiceId") Long invoiceId);

    @Query("""
            select coalesce(sum(t.refundTotal), 0) from TraHang t
            where t.createdAt >= :fromTime and t.createdAt < :untilTime
            """)
    double sumRefunds(@Param("fromTime") LocalDateTime fromTime, @Param("untilTime") LocalDateTime untilTime);

    @Query("""
            select count(t) from TraHang t
            where t.createdAt >= :fromTime and t.createdAt < :untilTime
            """)
    long countReturns(@Param("fromTime") LocalDateTime fromTime, @Param("untilTime") LocalDateTime untilTime);

    /** Giá vốn của hàng được trả lại (để trừ khỏi giá vốn hàng bán khi tính lợi nhuận). */
    @Query("""
            select coalesce(sum(l.quantity * l.invoiceLine.giaVonTaiThoiDiem), 0) from ChiTietTraHang l
            where l.traHang.createdAt >= :fromTime and l.traHang.createdAt < :untilTime
            and l.invoiceLine.giaVonTaiThoiDiem is not null
            """)
    double sumReturnedCost(@Param("fromTime") LocalDateTime fromTime, @Param("untilTime") LocalDateTime untilTime);

    /** Tiền thực trả khách (không gồm phần trừ nợ) theo phương thức do một nhân viên chi ra, dùng khi chốt ca. */
    @Query("""
            select coalesce(sum(t.refundTotal - coalesce(t.truNo, 0)), 0) from TraHang t
            where t.createdBy.id = :userId and t.refundMethod = :method

            and t.createdAt >= :fromTime and t.createdAt < :untilTime
            """)
    double sumRefundsByUserAndMethod(@Param("userId") Long userId, @Param("method") PaymentMethod method,
                                     @Param("fromTime") LocalDateTime fromTime,
                                     @Param("untilTime") LocalDateTime untilTime);

    @Query("""
            select count(t) from TraHang t
            where t.createdBy.id = :userId and t.createdAt >= :fromTime and t.createdAt < :untilTime
            """)
    long countByUserBetween(@Param("userId") Long userId, @Param("fromTime") LocalDateTime fromTime,
                            @Param("untilTime") LocalDateTime untilTime);

    /** Tiền hoàn trên hóa đơn do từng thu ngân bán (để trừ vào doanh thu tính hoa hồng): {mã thu ngân, tổng}. */
    @Query("""
            select t.invoice.thuNgan.id, sum(t.refundTotal) from TraHang t
            where t.invoice.thuNgan is not null and t.createdAt >= :fromTime and t.createdAt < :untilTime
            group by t.invoice.thuNgan.id
            """)
    List<Object[]> sumRefundsBySeller(@Param("fromTime") LocalDateTime fromTime,
                                      @Param("untilTime") LocalDateTime untilTime);
}

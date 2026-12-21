package com.vuhuutuan.Project.repository;

import com.vuhuutuan.Project.model.HoaDon;
import com.vuhuutuan.Project.model.KhachHang;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface HoaDonRepository extends JpaRepository<HoaDon, Long> {
    java.util.List<HoaDon> findAllByOrderByThoiGianThanhToanDesc();
    boolean existsByKhachHang(KhachHang khachHang);
    java.util.Optional<HoaDon> findByPaymentTransId(String paymentTransId);

    @Query(
            value = """
                    select h from HoaDon h left join h.khachHang k
                    where ((:invoiceId is null and :customerName is null)
                        or (:invoiceId is not null and h.maHoaDon = :invoiceId)
                        or (:customerName is not null and lower(k.hoTen) like :customerName))
                    and (:fromTime is null or h.thoiGianThanhToan >= :fromTime)
                    and (:untilTime is null or h.thoiGianThanhToan < :untilTime)
                    and (:cancelled is null or h.cancelled = :cancelled)
                    """,
            countQuery = """
                    select count(h) from HoaDon h left join h.khachHang k
                    where ((:invoiceId is null and :customerName is null)
                        or (:invoiceId is not null and h.maHoaDon = :invoiceId)
                        or (:customerName is not null and lower(k.hoTen) like :customerName))
                    and (:fromTime is null or h.thoiGianThanhToan >= :fromTime)
                    and (:untilTime is null or h.thoiGianThanhToan < :untilTime)
                    and (:cancelled is null or h.cancelled = :cancelled)
                    """
    )
    Page<HoaDon> searchHistory(
            @Param("invoiceId") Long invoiceId,
            @Param("customerName") String customerName,
            @Param("fromTime") java.time.LocalDateTime fromTime,
            @Param("untilTime") java.time.LocalDateTime untilTime,
            @Param("cancelled") Boolean cancelled,
            Pageable pageable
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select h from HoaDon h where h.maHoaDon = :id")
    java.util.Optional<HoaDon> findByIdForUpdate(@Param("id") Long id);

    // Trang tổng quan
    java.util.List<HoaDon> findByCancelledFalseAndThoiGianThanhToanGreaterThanEqual(java.time.LocalDateTime from);

    java.util.List<HoaDon> findTop6ByOrderByThoiGianThanhToanDesc();

    @Query("""
            select coalesce(sum(h.tongTien), 0) from HoaDon h
            where h.cancelled = false and h.thoiGianThanhToan >= :fromTime and h.thoiGianThanhToan < :untilTime
            """)
    Double sumRevenue(@Param("fromTime") java.time.LocalDateTime fromTime,
                      @Param("untilTime") java.time.LocalDateTime untilTime);

    // Chăm sóc khách hàng: thống kê mua hàng của từng khách thành viên (bỏ hóa đơn đã hủy)
    interface CustomerPurchaseStats {
        Long getCustomerId();

        Long getInvoiceCount();

        Long getRecentInvoiceCount();

        Double getTotalSpent();

        java.time.LocalDateTime getFirstPurchase();

        java.time.LocalDateTime getLastPurchase();
    }

    @Query("""
            select h.khachHang.maKhachHang as customerId, count(h) as invoiceCount,
                   sum(case when h.thoiGianThanhToan >= :recentFrom then 1 else 0 end) as recentInvoiceCount,
                   coalesce(sum(h.tongTien), 0) as totalSpent,
                   min(h.thoiGianThanhToan) as firstPurchase, max(h.thoiGianThanhToan) as lastPurchase
            from HoaDon h
            where h.cancelled = false and h.khachHang is not null
            group by h.khachHang.maKhachHang
            """)
    java.util.List<CustomerPurchaseStats> findCustomerPurchaseStats(
            @Param("recentFrom") java.time.LocalDateTime recentFrom);

    java.util.List<HoaDon> findByKhachHangOrderByThoiGianThanhToanDesc(KhachHang khachHang);

    // Top khách mua nhiều nhất theo tổng tiền (bỏ hóa đơn đã hủy, bỏ khách lẻ)
    interface CustomerSpending {
        Long getCustomerId();

        String getCustomerName();

        String getPhone();

        Long getInvoiceCount();

        Double getTotalSpent();
    }

    @Query("""
            select k.maKhachHang as customerId, k.hoTen as customerName, k.soDienThoai as phone,
                   count(h) as invoiceCount, coalesce(sum(h.tongTien), 0) as totalSpent
            from HoaDon h join h.khachHang k
            where h.cancelled = false and h.thoiGianThanhToan >= :fromTime and h.thoiGianThanhToan < :untilTime
            group by k.maKhachHang, k.hoTen, k.soDienThoai
            order by sum(h.tongTien) desc
            """)
    java.util.List<CustomerSpending> findTopCustomers(
            @Param("fromTime") java.time.LocalDateTime fromTime,
            @Param("untilTime") java.time.LocalDateTime untilTime);

    // Hoa hồng: doanh thu theo thu ngân (bỏ hóa đơn đã hủy)
    @Query("""
            select h.thuNgan.id, count(h), coalesce(sum(h.tongTien), 0) from HoaDon h
            where h.cancelled = false and h.thuNgan is not null
              and h.thoiGianThanhToan >= :fromTime and h.thoiGianThanhToan < :untilTime
            group by h.thuNgan.id
            """)
    java.util.List<Object[]> sumRevenueByCashier(
            @Param("fromTime") java.time.LocalDateTime fromTime,
            @Param("untilTime") java.time.LocalDateTime untilTime);

    /**
     * Chốt ca: hóa đơn chưa hủy của một thu ngân theo phương thức thanh toán: {phương thức, số hóa đơn, tổng tiền,
     * tổng phần chuyển khoản, số hóa đơn có phần chuyển khoản, tổng ghi nợ, số hóa đơn ghi nợ, số hóa đơn không có phần tiền mặt}.
     */
    @Query("""
            select h.phuongThucThanhToan, count(h), coalesce(sum(h.tongTien), 0),
                   coalesce(sum(h.tienChuyenKhoan), 0), sum(case when h.tienChuyenKhoan > 0 then 1 else 0 end),
                   coalesce(sum(h.tienNo), 0), sum(case when h.tienNo > 0 then 1 else 0 end),
                   sum(case when (h.tienChuyenKhoan > 0 or h.tienNo > 0)
                       and coalesce(h.tienChuyenKhoan, 0) + coalesce(h.tienNo, 0) >= h.tongTien then 1 else 0 end)
            from HoaDon h
            where h.thuNgan.id = :cashierId and h.cancelled = false
            and h.thoiGianThanhToan >= :fromTime and h.thoiGianThanhToan < :untilTime
            group by h.phuongThucThanhToan
            """)
    java.util.List<Object[]> sumByCashierAndMethod(
            @Param("cashierId") Long cashierId,
            @Param("fromTime") java.time.LocalDateTime fromTime,
            @Param("untilTime") java.time.LocalDateTime untilTime);
}

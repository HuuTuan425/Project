package com.vuhuutuan.Project.repository;

import com.vuhuutuan.Project.model.ChiTietHoaDon;
import com.vuhuutuan.Project.model.MatHang;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ChiTietHoaDonRepository extends JpaRepository<ChiTietHoaDon, Long> {
    boolean existsByMatHang(MatHang matHang);

    /** Doanh số theo mặt hàng (bỏ hóa đơn đã hủy), dùng cho báo cáo mặt hàng bán chạy. */
    interface ProductSales {
        Long getProductId();

        String getProductName();

        Long getQuantity();

        Double getRevenue();
    }

    @org.springframework.data.jpa.repository.Query("""
            select d.matHang.maMatHang as productId, d.matHang.tenMatHang as productName,
                   sum(d.soLuong) as quantity, sum(d.soLuong * d.giaTaiThoiDiem) as revenue
            from ChiTietHoaDon d
            where d.hoaDon.cancelled = false
              and d.hoaDon.thoiGianThanhToan >= :fromTime and d.hoaDon.thoiGianThanhToan < :untilTime
            group by d.matHang.maMatHang, d.matHang.tenMatHang
            """)
    java.util.List<ProductSales> findProductSales(
            @org.springframework.data.repository.query.Param("fromTime") java.time.LocalDateTime fromTime,
            @org.springframework.data.repository.query.Param("untilTime") java.time.LocalDateTime untilTime);

    /** Các mặt hàng một khách thành viên đã mua (bỏ hóa đơn đã hủy). */
    @org.springframework.data.jpa.repository.Query("""
            select d.matHang.maMatHang as productId, d.matHang.tenMatHang as productName,
                   sum(d.soLuong) as quantity, sum(d.soLuong * d.giaTaiThoiDiem) as revenue
            from ChiTietHoaDon d
            where d.hoaDon.cancelled = false and d.hoaDon.khachHang.maKhachHang = :customerId
            group by d.matHang.maMatHang, d.matHang.tenMatHang
            order by sum(d.soLuong) desc
            """)
    java.util.List<ProductSales> findProductSalesByCustomer(
            @org.springframework.data.repository.query.Param("customerId") Long customerId);
}

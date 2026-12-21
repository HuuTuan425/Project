package com.vuhuutuan.Project.repository;

import com.vuhuutuan.Project.model.ChiTietHoaDon;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

/** Các truy vấn cho báo cáo hàng bán chạy, bán chậm (bỏ hóa đơn đã hủy). */
public interface BaoCaoHangHoaRepository extends Repository<ChiTietHoaDon, Long> {
    /** {mã hóa đơn, tổng tiền hóa đơn, mã mặt hàng, số lượng, đơn giá, giá vốn}. */
    @Query("""
            select h.maHoaDon, h.tongTien, d.matHang.maMatHang, d.soLuong, d.giaTaiThoiDiem, d.giaVonTaiThoiDiem
            from ChiTietHoaDon d join d.hoaDon h
            where h.cancelled = false and h.thoiGianThanhToan >= :fromTime and h.thoiGianThanhToan < :untilTime
            """)
    List<Object[]> findSoldLines(@Param("fromTime") LocalDateTime from, @Param("untilTime") LocalDateTime until);

    /** Hàng khách trả lại: {mã mặt hàng, số lượng, tiền hoàn, giá vốn}. */
    @Query("""
            select l.product.maMatHang, l.quantity, l.refundAmount, l.invoiceLine.giaVonTaiThoiDiem from ChiTietTraHang l
            where l.traHang.createdAt >= :fromTime and l.traHang.createdAt < :untilTime
            """)
    List<Object[]> findReturnedLines(@Param("fromTime") LocalDateTime from, @Param("untilTime") LocalDateTime until);

    /** {mã mặt hàng, lần bán gần nhất}. */
    @Query("""
            select d.matHang.maMatHang, max(h.thoiGianThanhToan) from ChiTietHoaDon d join d.hoaDon h
            where h.cancelled = false group by d.matHang.maMatHang
            """)
    List<Object[]> findLastSold();

    /** {mã mặt hàng, tiền vốn của hàng còn trong các lô}. */
    @Query("""
            select b.product.maMatHang, sum(b.remainingQuantity * b.unitCost) from ProductBatch b
            where b.remainingQuantity > 0 group by b.product.maMatHang
            """)
    List<Object[]> sumStockCost();
}

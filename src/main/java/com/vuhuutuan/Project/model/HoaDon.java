package com.vuhuutuan.Project.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.List;

@Entity
@Table(name = "hoa_don")
public class HoaDon {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "ma_hoa_don")
    private Long maHoaDon;

    @ManyToOne
    @JoinColumn(name = "ma_khach_hang")
    private KhachHang khachHang;

    @Column(name = "thoi_gian_thanh_toan")
    private LocalDateTime thoiGianThanhToan;

    @Column(name = "tong_tien")
    private Double tongTien;

    @Column(name = "diem_thuong_cong")
    private Integer diemThuongCong;

    @Column(name = "diem_thuong_dung", nullable = false)
    private Integer diemThuongDung = 0;

    @Enumerated(EnumType.STRING)
    @Column(name = "phuong_thuc_thanh_toan", nullable = false, length = 20)
    private PaymentMethod phuongThucThanhToan;

    @Column(name = "tien_khach_tra")
    private Double tienKhachTra;

    @Column(name = "tien_thua")
    private Double tienThua;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ma_thu_ngan")
    private AppUser thuNgan;

    @Column(name = "da_huy", nullable = false)
    private boolean cancelled;

    @Column(name = "ngay_huy")
    private LocalDateTime cancelledAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "nguoi_huy")
    private AppUser cancelledBy;

    @Column(name = "ly_do_huy", length = 500)
    private String cancellationReason;

    /** Tiền giảm nhờ khuyến mãi (mua tặng, combo, giảm theo hóa đơn, mã giảm giá). */
    @Column(name = "giam_gia_khuyen_mai")
    private Double promotionDiscount;

    @Column(name = "khuyen_mai_ap_dung", length = 500)
    private String promotionDetails;

    @Column(name = "ma_giam_gia", length = 30)
    private String voucherCode;

    @Column(name = "ma_giao_dich", length = 50, unique = true)
    private String paymentTransId;

    /** Phần chuyển khoản khi khách trả nhiều cách. Chỉ có ở hóa đơn tiền mặt; phần còn lại là tiền mặt. */
    @Column(name = "tien_chuyen_khoan")
    private Double tienChuyenKhoan;

    /** Phần khách mua nợ lúc lập hóa đơn. Chỉ có ở hóa đơn tiền mặt. */
    @Column(name = "tien_no")
    private Double tienNo;

    public double getTienChuyenKhoan() {
        return tienChuyenKhoan == null ? 0 : tienChuyenKhoan;
    }

    public void setTienChuyenKhoan(double amount) {
        this.tienChuyenKhoan = amount > 0 ? amount : null;
    }

    public double getTienNo() {
        return tienNo == null ? 0 : tienNo;
    }

    public void setTienNo(double amount) {
        this.tienNo = amount > 0 ? amount : null;
    }

    /** Khách trả nhiều cách hoặc có mua nợ. */
    public boolean isChiaThanhToan() {
        return getTienChuyenKhoan() > 0 || getTienNo() > 0;
    }

    /** Phần trả bằng tiền mặt (đã trừ tiền thối). */
    public double getTienMat() {
        if (phuongThucThanhToan != null && phuongThucThanhToan != PaymentMethod.TIEN_MAT) {
            return 0;
        }
        return Math.max(0, (tongTien == null ? 0 : tongTien) - getTienChuyenKhoan() - getTienNo());
    }

    /** Tên cách thanh toán để hiển thị, ví dụ "Tiền mặt + Chuyển khoản + Ghi nợ". */
    public String getTenThanhToan() {
        if (!isChiaThanhToan()) {
            return phuongThucThanhToan == null ? PaymentMethod.TIEN_MAT.getDisplayName()
                    : phuongThucThanhToan.getDisplayName();
        }
        List<String> parts = new java.util.ArrayList<>();
        if (getTienMat() > 0) {
            parts.add(PaymentMethod.TIEN_MAT.getDisplayName());
        }
        if (getTienChuyenKhoan() > 0) {
            parts.add(PaymentMethod.CHUYEN_KHOAN.getDisplayName());
        }
        if (getTienNo() > 0) {
            parts.add("Ghi nợ");
        }
        return String.join(" + ", parts);
    }

    /** Tiền thuế GTGT đã nằm trong tổng tiền; để trống với hóa đơn lập trước khi có tính thuế. */
    @Column(name = "tien_thue")
    private Double vatAmount;

    public Double getVatAmount() {
        return vatAmount;
    }

    public void setVatAmount(Double vatAmount) {
        this.vatAmount = vatAmount;
    }

    /** Thuế tách theo từng mức thuế suất; rỗng nếu hóa đơn không có mặt hàng nào khai thuế. */
    public List<com.vuhuutuan.Project.service.ThueGtgt.Row> getVatRows() {
        if (vatAmount == null || chiTiet == null) {
            return List.of();
        }
        var rows = com.vuhuutuan.Project.service.ThueGtgt.breakdown(chiTiet, tongTien);
        return rows.stream().anyMatch(row -> row.rate() != null) ? rows : List.of();
    }

    // Liên kết 1-N với ChiTietHoaDon
    @OneToMany(mappedBy = "hoaDon", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ChiTietHoaDon> chiTiet;

    public Long getMaHoaDon() {
        return maHoaDon;
    }

    public void setMaHoaDon(Long maHoaDon) {
        this.maHoaDon = maHoaDon;
    }

    public KhachHang getKhachHang() {
        return khachHang;
    }

    public void setKhachHang(KhachHang khachHang) {
        this.khachHang = khachHang;
    }

    public LocalDateTime getThoiGianThanhToan() {
        return thoiGianThanhToan;
    }

    public void setThoiGianThanhToan(LocalDateTime thoiGianThanhToan) {
        this.thoiGianThanhToan = thoiGianThanhToan;
    }

    public Double getTongTien() {
        return tongTien;
    }

    public void setTongTien(Double tongTien) {
        this.tongTien = tongTien;
    }

    public Integer getDiemThuongCong() {
        return diemThuongCong;
    }

    public void setDiemThuongCong(Integer diemThuongCong) {
        this.diemThuongCong = diemThuongCong;
    }

    public Integer getDiemThuongDung() {
        return diemThuongDung;
    }

    public void setDiemThuongDung(Integer diemThuongDung) {
        this.diemThuongDung = diemThuongDung;
    }

    public PaymentMethod getPhuongThucThanhToan() {
        return phuongThucThanhToan;
    }

    public void setPhuongThucThanhToan(PaymentMethod phuongThucThanhToan) {
        this.phuongThucThanhToan = phuongThucThanhToan;
    }

    public Double getTienKhachTra() {
        return tienKhachTra;
    }

    public void setTienKhachTra(Double tienKhachTra) {
        this.tienKhachTra = tienKhachTra;
    }

    public Double getTienThua() {
        return tienThua;
    }

    public void setTienThua(Double tienThua) {
        this.tienThua = tienThua;
    }

    public AppUser getThuNgan() {
        return thuNgan;
    }

    public void setThuNgan(AppUser thuNgan) {
        this.thuNgan = thuNgan;
    }

    public List<ChiTietHoaDon> getChiTiet() {
        return chiTiet;
    }

    public void setChiTiet(List<ChiTietHoaDon> chiTiet) {
        this.chiTiet = chiTiet;
    }

    public boolean isCancelled() {
        return cancelled;
    }

    public void setCancelled(boolean cancelled) {
        this.cancelled = cancelled;
    }

    public LocalDateTime getCancelledAt() {
        return cancelledAt;
    }

    public void setCancelledAt(LocalDateTime cancelledAt) {
        this.cancelledAt = cancelledAt;
    }

    public AppUser getCancelledBy() {
        return cancelledBy;
    }

    public void setCancelledBy(AppUser cancelledBy) {
        this.cancelledBy = cancelledBy;
    }

    public String getCancellationReason() {
        return cancellationReason;
    }

    public void setCancellationReason(String cancellationReason) {
        this.cancellationReason = cancellationReason;
    }

    public String getPaymentTransId() {
        return paymentTransId;
    }

    public void setPaymentTransId(String paymentTransId) {
        this.paymentTransId = paymentTransId;
    }

    public Double getPromotionDiscount() {
        return promotionDiscount == null ? 0 : promotionDiscount;
    }

    public void setPromotionDiscount(Double promotionDiscount) {
        this.promotionDiscount = promotionDiscount;
    }

    public String getPromotionDetails() {
        return promotionDetails;
    }

    public void setPromotionDetails(String promotionDetails) {
        this.promotionDetails = promotionDetails;
    }

    public String getVoucherCode() {
        return voucherCode;
    }

    public void setVoucherCode(String voucherCode) {
        this.voucherCode = voucherCode;
    }
}

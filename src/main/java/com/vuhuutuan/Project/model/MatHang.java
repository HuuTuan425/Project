package com.vuhuutuan.Project.model;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "mat_hang")
public class MatHang {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "ma_mat_hang")
    private Long maMatHang;

    @Column(name = "ten_mat_hang")
    @NotBlank(message = "Tên mặt hàng không được để trống.")
    @jakarta.validation.constraints.Size(max = 150, message = "Tên mặt hàng tối đa 150 ký tự.")
    private String tenMatHang;

    // Bắt buộc chọn danh mục: kiểm tra ở controller vì form gửi mã danh mục (danhMucId)
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "ma_danh_muc")
    private DanhMuc danhMuc;

    @Column(name = "gia_ban_goc")
    @NotNull(message = "Vui lòng nhập giá bán.")
    @Positive(message = "Giá bán phải lớn hơn 0.")
    private Double giaBanGoc;

    @Column(name = "ma_vach", length = 50, unique = true)
    @jakarta.validation.constraints.Size(max = 50, message = "Mã vạch tối đa 50 ký tự.")
    @jakarta.validation.constraints.Pattern(regexp = "^[0-9A-Za-z-]*$",
            message = "Mã vạch chỉ gồm chữ số, chữ cái không dấu hoặc dấu gạch ngang.")
    private String maVach;

    @Column(name = "don_vi_tinh", nullable = false, length = 20)
    @jakarta.validation.constraints.Size(max = 20, message = "Đơn vị tính tối đa 20 ký tự.")
    private String donViTinh = "cái";

    /** Hàng cân ký (rau, thịt, trái cây...): giá tính theo kg, tồn kho và số lượng lưu theo gam. */
    @Column(name = "ban_theo_can", nullable = false)
    private boolean banTheoCan;

    /** Đơn vị lớn để nhập hoặc bán theo lô, ví dụ thùng; heSoQuyDoi là số đơn vị lẻ trong 1 đơn vị lớn. */
    @Column(name = "don_vi_lon", length = 20)
    @jakarta.validation.constraints.Size(max = 20, message = "Đơn vị lớn tối đa 20 ký tự.")
    private String donViLon;

    @Column(name = "he_so_quy_doi")
    private Integer heSoQuyDoi;

    @Column(name = "hang_san_xuat")
    private String hangSanXuat;

    @Column(name = "ngay_san_xuat")
    private LocalDate ngaySanXuat;

    @Column(name = "han_su_dung")
    private LocalDate hanSuDung;

    @Column(name = "gia_khuyen_mai")
    private Double giaKhuyenMai;

    @Column(name = "thoi_gian_bat_dau_km")
    private LocalDateTime thoiGianBatDauKM;

    @Column(name = "thoi_gian_ket_thuc_km")
    private LocalDateTime thoiGianKetThucKM;

    @Column(name = "quantity_in_stock", nullable = false)
    private Integer quantityInStock = 0;

    /** Mức tồn kho tối thiểu, tính theo đơn vị tính giá (kg với hàng cân ký, còn lại là đơn vị tính). */
    @Column(name = "ton_kho_toi_thieu", nullable = false)
    @NotNull(message = "Vui lòng nhập mức tồn kho tối thiểu.")
    @jakarta.validation.constraints.Min(value = 0, message = "Mức tồn kho tối thiểu không được âm.")
    @jakarta.validation.constraints.Max(value = 1_000_000, message = "Mức tồn kho tối thiểu quá lớn.")
    private Integer tonKhoToiThieu = 10;

    @Column(name = "da_xoa_luc")
    private LocalDateTime deletedAt;

    /** Thuế suất GTGT (%): 0, 5, 8, 10; để trống là không tính thuế. Giá bán đã gồm thuế. */
    @Column(name = "thue_suat")
    private Integer thueSuat;

    public Integer getThueSuat() {
        return thueSuat;
    }

    public void setThueSuat(Integer thueSuat) {
        this.thueSuat = thueSuat;
    }

    public Integer getTonKhoToiThieu() {
        return tonKhoToiThieu;
    }

    public void setTonKhoToiThieu(Integer tonKhoToiThieu) {
        this.tonKhoToiThieu = tonKhoToiThieu;
    }

    /** Mức tối thiểu đổi sang đơn vị lưu kho (gam với hàng cân ký) để so với số lượng tồn. */
    public int getTonKhoToiThieuCoSo() {
        return (tonKhoToiThieu == null ? 0 : tonKhoToiThieu) * getHeSoGia();
    }

    /** Còn hàng nhưng đã chạm mức tồn kho tối thiểu: nên lập đơn đặt hàng. */
    public boolean isSapHetHang() {
        int stock = quantityInStock == null ? 0 : quantityInStock;
        return stock > 0 && stock <= getTonKhoToiThieuCoSo();
    }

    public Double getGiaApDung(LocalDateTime thoiDiem) {
        if (giaKhuyenMai == null || giaKhuyenMai <= 0) {
            return giaBanGoc;
        }
        if (thoiGianBatDauKM != null && thoiDiem.isBefore(thoiGianBatDauKM)) {
            return giaBanGoc;
        }
        if (thoiGianKetThucKM != null && thoiDiem.isAfter(thoiGianKetThucKM)) {
            return giaBanGoc;
        }
        return giaKhuyenMai;
    }

    public String getTrangThaiHienThi() {
        return quantityInStock != null && quantityInStock > 0 ? "Còn hàng" : "Hết hàng";
    }

    public boolean isConHang() {
        return quantityInStock != null && quantityInStock > 0;
    }

    public Long getMaMatHang() {
        return maMatHang;
    }

    public void setMaMatHang(Long maMatHang) {
        this.maMatHang = maMatHang;
    }

    public String getTenMatHang() {
        return tenMatHang;
    }

    public void setTenMatHang(String tenMatHang) {
        this.tenMatHang = tenMatHang;
    }

    public DanhMuc getDanhMuc() {
        return danhMuc;
    }

    public void setDanhMuc(DanhMuc danhMuc) {
        this.danhMuc = danhMuc;
    }

    public Double getGiaBanGoc() {
        return giaBanGoc;
    }

    public void setGiaBanGoc(Double giaBanGoc) {
        this.giaBanGoc = giaBanGoc;
    }

    public String getHangSanXuat() {
        return hangSanXuat;
    }

    public void setHangSanXuat(String hangSanXuat) {
        this.hangSanXuat = hangSanXuat;
    }

    public LocalDate getNgaySanXuat() {
        return ngaySanXuat;
    }

    public void setNgaySanXuat(LocalDate ngaySanXuat) {
        this.ngaySanXuat = ngaySanXuat;
    }

    public LocalDate getHanSuDung() {
        return hanSuDung;
    }

    public void setHanSuDung(LocalDate hanSuDung) {
        this.hanSuDung = hanSuDung;
    }

    public Double getGiaKhuyenMai() {
        return giaKhuyenMai;
    }

    public void setGiaKhuyenMai(Double giaKhuyenMai) {
        this.giaKhuyenMai = giaKhuyenMai;
    }

    public LocalDateTime getThoiGianBatDauKM() {
        return thoiGianBatDauKM;
    }

    public void setThoiGianBatDauKM(LocalDateTime thoiGianBatDauKM) {
        this.thoiGianBatDauKM = thoiGianBatDauKM;
    }

    public LocalDateTime getThoiGianKetThucKM() {
        return thoiGianKetThucKM;
    }

    public void setThoiGianKetThucKM(LocalDateTime thoiGianKetThucKM) {
        this.thoiGianKetThucKM = thoiGianKetThucKM;
    }

    public Integer getQuantityInStock() {
        return quantityInStock;
    }

    public void setQuantityInStock(Integer quantityInStock) {
        this.quantityInStock = quantityInStock;
    }

    public LocalDateTime getDeletedAt() {
        return deletedAt;
    }

    public void setDeletedAt(LocalDateTime deletedAt) {
        this.deletedAt = deletedAt;
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }

    public String getMaVach() {
        return maVach;
    }

    public void setMaVach(String maVach) {
        this.maVach = maVach == null || maVach.isBlank() ? null : maVach.trim();
    }

    public String getDonViTinh() {
        if (banTheoCan) {
            return "kg";
        }
        return donViTinh == null || donViTinh.isBlank() ? "cái" : donViTinh;
    }

    public void setDonViTinh(String donViTinh) {
        this.donViTinh = donViTinh == null || donViTinh.isBlank() ? "cái" : donViTinh.trim();
    }

    public boolean isBanTheoCan() {
        return banTheoCan;
    }

    public void setBanTheoCan(boolean banTheoCan) {
        this.banTheoCan = banTheoCan;
    }

    public String getDonViLon() {
        return donViLon;
    }

    public void setDonViLon(String donViLon) {
        this.donViLon = donViLon == null || donViLon.isBlank() ? null : donViLon.trim();
    }

    public Integer getHeSoQuyDoi() {
        return heSoQuyDoi;
    }

    public void setHeSoQuyDoi(Integer heSoQuyDoi) {
        this.heSoQuyDoi = heSoQuyDoi;
    }

    /** Có đơn vị lớn hợp lệ để quy đổi (ví dụ 1 thùng = 24 lon). */
    public boolean isCoDonViLon() {
        return !banTheoCan && donViLon != null && heSoQuyDoi != null && heSoQuyDoi > 1;
    }

    /** Đơn vị lưu trong kho: gam với hàng cân ký, còn lại là đơn vị tính. */
    public String getDonViCoSo() {
        return banTheoCan ? "g" : getDonViTinh();
    }

    /** Số đơn vị lưu kho trong 1 đơn vị tính giá: 1000 gam cho 1 kg, 1 với hàng thường. */
    public int getHeSoGia() {
        return banTheoCan ? 1000 : 1;
    }

    /** Giá bán áp dụng cho 1 đơn vị lưu kho (1 gam với hàng cân ký). */
    public Double getGiaCoSo(LocalDateTime thoiDiem) {
        Double price = getGiaApDung(thoiDiem);
        return price == null ? null : price / getHeSoGia();
    }

    /** Hiển thị số lượng lưu kho theo cách người dùng đọc: 1,25 kg hoặc 50 lon (2 thùng 2 lon). */
    public String formatSoLuong(Integer soLuongCoSo) {
        int quantity = soLuongCoSo == null ? 0 : soLuongCoSo;
        if (banTheoCan) {
            java.math.BigDecimal kg = java.math.BigDecimal.valueOf(quantity)
                    .divide(java.math.BigDecimal.valueOf(1000)).stripTrailingZeros();
            return kg.toPlainString().replace('.', ',') + " kg";
        }
        String text = quantity + " " + getDonViTinh();
        if (isCoDonViLon() && Math.abs(quantity) >= heSoQuyDoi) {
            int big = quantity / heSoQuyDoi;
            int rest = quantity % heSoQuyDoi;
            text += " (" + big + " " + donViLon + (rest != 0 ? " " + rest + " " + getDonViTinh() : "") + ")";
        }
        return text;
    }

    public String getTonKhoHienThi() {
        return formatSoLuong(quantityInStock);
    }

    /** Đơn vị tính giá hiển thị: "kg" với hàng cân ký. */
    public String getDonViGia() {
        return banTheoCan ? "kg" : getDonViTinh();
    }

    /**
     * Đổi số lượng người dùng nhập sang đơn vị lưu kho. Hàng cân ký nhập theo kg (chấp nhận 0,5 hoặc 0.5),
     * nhập theo đơn vị lớn thì nhân hệ số quy đổi; hàng thường phải là số nguyên.
     */
    public int parseSoLuong(String text, boolean theoDonViLon) {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("Thiếu số lượng của \"" + tenMatHang + "\".");
        }
        java.math.BigDecimal value;
        try {
            value = new java.math.BigDecimal(text.trim().replace(',', '.'));
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Số lượng của \"" + tenMatHang + "\" không hợp lệ.");
        }
        if (banTheoCan) {
            java.math.BigDecimal grams = value.multiply(java.math.BigDecimal.valueOf(1000));
            if (grams.stripTrailingZeros().scale() > 0) {
                throw new IllegalArgumentException("Cân nặng của \"" + tenMatHang + "\" chỉ lấy tới gam (3 chữ số thập phân).");
            }
            return grams.intValueExact();
        }
        if (value.stripTrailingZeros().scale() > 0) {
            throw new IllegalArgumentException("Số lượng của \"" + tenMatHang + "\" phải là số nguyên.");
        }
        int quantity = value.intValueExact();
        return theoDonViLon && isCoDonViLon() ? Math.multiplyExact(quantity, heSoQuyDoi) : quantity;
    }
}

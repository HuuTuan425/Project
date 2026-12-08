package com.vuhuutuan.Project.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.text.NumberFormat;
import java.time.LocalDateTime;
import java.util.Locale;

@Entity
@Table(name = "khuyen_mai")
public class KhuyenMai {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "ma_khuyen_mai")
    private Long id;

    @Column(name = "ten", nullable = false, length = 150)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "loai", nullable = false, length = 20)
    private LoaiKhuyenMai type;

    /** Mặt hàng được khuyến mãi (mua X tặng Y) hoặc mặt hàng thứ nhất của combo. */
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "ma_mat_hang")
    private MatHang product;

    /** Mặt hàng thứ hai của combo. */
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "ma_mat_hang_2")
    private MatHang product2;

    @Column(name = "so_luong_mua")
    private Integer buyQuantity;

    @Column(name = "so_luong_tang")
    private Integer freeQuantity;

    /** Phần trăm giảm (giảm %), số tiền giảm (giảm tiền) hoặc số tiền giảm cho mỗi combo. */
    @Column(name = "gia_tri")
    private Double value;

    @Column(name = "don_toi_thieu")
    private Double minimumOrder;

    @Column(name = "giam_toi_da")
    private Double maximumDiscount;

    /** Mã giảm giá khách đưa ra; để trống thì khuyến mãi tự áp dụng. */
    @Column(name = "ma_code", length = 30, unique = true)
    private String code;

    @Column(name = "bat_dau")
    @org.springframework.format.annotation.DateTimeFormat(pattern = "yyyy-MM-dd'T'HH:mm")
    private LocalDateTime startsAt;

    @Column(name = "ket_thuc")
    @org.springframework.format.annotation.DateTimeFormat(pattern = "yyyy-MM-dd'T'HH:mm")
    private LocalDateTime endsAt;

    @Column(name = "dang_hoat_dong", nullable = false)
    private boolean active = true;

    @Column(name = "gioi_han_luot")
    private Integer usageLimit;

    @Column(name = "so_lan_da_dung", nullable = false)
    private Integer usageCount = 0;

    @Column(name = "ngay_tao", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    public boolean isRunning(LocalDateTime time) {
        return active
                && (startsAt == null || !time.isBefore(startsAt))
                && (endsAt == null || time.isBefore(endsAt))
                && (usageLimit == null || usageCount == null || usageCount < usageLimit);
    }

    /** Trạng thái hiển thị trong danh sách. */
    public String getStatusText() {
        LocalDateTime now = LocalDateTime.now();
        if (!active) return "Đã tắt";
        if (startsAt != null && now.isBefore(startsAt)) return "Sắp diễn ra";
        if (endsAt != null && !now.isBefore(endsAt)) return "Đã kết thúc";
        if (usageLimit != null && usageCount != null && usageCount >= usageLimit) return "Hết lượt";
        return "Đang chạy";
    }

    /** Mô tả ngắn điều kiện khuyến mãi, ví dụ "Mua 2 tặng 1 Mì Hảo Hảo". */
    public String getSummary() {
        NumberFormat money = NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN"));
        String min = minimumOrder != null && minimumOrder > 0 ? " cho hóa đơn từ " + money.format(minimumOrder) + " đ" : "";
        return switch (type) {
            case MUA_TANG -> "Mua " + buyQuantity + " tặng " + freeQuantity + " " + (product == null ? "" : product.getTenMatHang());
            case COMBO -> "Mua " + (product == null ? "?" : product.getTenMatHang()) + " + "
                    + (product2 == null ? "?" : product2.getTenMatHang()) + ", giảm " + money.format(value == null ? 0 : value) + " đ mỗi combo";
            case GIAM_PHAN_TRAM -> "Giảm " + (value == null ? 0 : value.intValue()) + "%" + min
                    + (maximumDiscount != null && maximumDiscount > 0 ? ", tối đa " + money.format(maximumDiscount) + " đ" : "");
            case GIAM_TIEN -> "Giảm " + money.format(value == null ? 0 : value) + " đ" + min;
        };
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name == null ? null : name.trim(); }
    public LoaiKhuyenMai getType() { return type; }
    public void setType(LoaiKhuyenMai type) { this.type = type; }
    public MatHang getProduct() { return product; }
    public void setProduct(MatHang product) { this.product = product; }
    public MatHang getProduct2() { return product2; }
    public void setProduct2(MatHang product2) { this.product2 = product2; }
    public Integer getBuyQuantity() { return buyQuantity; }
    public void setBuyQuantity(Integer buyQuantity) { this.buyQuantity = buyQuantity; }
    public Integer getFreeQuantity() { return freeQuantity; }
    public void setFreeQuantity(Integer freeQuantity) { this.freeQuantity = freeQuantity; }
    public Double getValue() { return value; }
    public void setValue(Double value) { this.value = value; }
    public Double getMinimumOrder() { return minimumOrder; }
    public void setMinimumOrder(Double minimumOrder) { this.minimumOrder = minimumOrder; }
    public Double getMaximumDiscount() { return maximumDiscount; }
    public void setMaximumDiscount(Double maximumDiscount) { this.maximumDiscount = maximumDiscount; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code == null || code.isBlank() ? null : code.trim().toUpperCase(Locale.ROOT); }
    public LocalDateTime getStartsAt() { return startsAt; }
    public void setStartsAt(LocalDateTime startsAt) { this.startsAt = startsAt; }
    public LocalDateTime getEndsAt() { return endsAt; }
    public void setEndsAt(LocalDateTime endsAt) { this.endsAt = endsAt; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public Integer getUsageLimit() { return usageLimit; }
    public void setUsageLimit(Integer usageLimit) { this.usageLimit = usageLimit; }
    public Integer getUsageCount() { return usageCount; }
    public void setUsageCount(Integer usageCount) { this.usageCount = usageCount; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}

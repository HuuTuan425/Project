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

import java.time.LocalDate;
import java.time.LocalDateTime;

/** Một khoản thu hoặc chi ngoài bán hàng. Ghi nhầm thì hủy, không xóa. */
@Entity
@Table(name = "thu_chi")
public class ThuChi {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "ma_thu_chi")
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "nhom", nullable = false, length = 30)
    private NhomThuChi category;

    /** Ngày phát sinh, dùng cho báo cáo lợi nhuận. */
    @Column(name = "ngay", nullable = false)
    private LocalDate date;

    @Column(name = "so_tien", nullable = false)
    private Double amount;

    @Enumerated(EnumType.STRING)
    @Column(name = "phuong_thuc", nullable = false, length = 20)
    private PaymentMethod method;

    /** Tiền lấy từ (hoặc bỏ vào) két của ca người ghi đang mở; được tính khi chốt ca. */
    @Column(name = "tu_ket", nullable = false)
    private boolean fromTill;

    @Column(name = "ghi_chu", length = 500)
    private String note;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "nguoi_tao", nullable = false)
    private AppUser createdBy;

    @Column(name = "tao_luc", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "huy_luc")
    private LocalDateTime voidedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "nguoi_huy")
    private AppUser voidedBy;

    @Column(name = "ly_do_huy", length = 500)
    private String voidReason;

    /** Khoản chi lương ghi từ bảng lương: tháng lương dạng 2026-12, mỗi tháng chỉ có một khoản. */
    @Column(name = "thang_luong", length = 7)
    private String payrollMonth;

    public String getPayrollMonth() { return payrollMonth; }
    public void setPayrollMonth(String payrollMonth) { this.payrollMonth = payrollMonth; }

    public boolean isVoided() { return voidedAt != null; }

    public Long getId() { return id; }
    public NhomThuChi getCategory() { return category; }
    public void setCategory(NhomThuChi category) { this.category = category; }
    public LocalDate getDate() { return date; }
    public void setDate(LocalDate date) { this.date = date; }
    public Double getAmount() { return amount; }
    public void setAmount(Double amount) { this.amount = amount; }
    public PaymentMethod getMethod() { return method; }
    public void setMethod(PaymentMethod method) { this.method = method; }
    public boolean isFromTill() { return fromTill; }
    public void setFromTill(boolean fromTill) { this.fromTill = fromTill; }
    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }
    public AppUser getCreatedBy() { return createdBy; }
    public void setCreatedBy(AppUser createdBy) { this.createdBy = createdBy; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getVoidedAt() { return voidedAt; }
    public void setVoidedAt(LocalDateTime voidedAt) { this.voidedAt = voidedAt; }
    public AppUser getVoidedBy() { return voidedBy; }
    public void setVoidedBy(AppUser voidedBy) { this.voidedBy = voidedBy; }
    public String getVoidReason() { return voidReason; }
    public void setVoidReason(String voidReason) { this.voidReason = voidReason; }
}

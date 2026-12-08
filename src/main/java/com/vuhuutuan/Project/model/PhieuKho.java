package com.vuhuutuan.Project.model;

import jakarta.persistence.CascadeType;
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
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Phiếu kho: ghi lại mỗi lần kiểm kho, xuất hủy hoặc xuất dùng nội bộ. */
@Entity
@Table(name = "phieu_kho")
public class PhieuKho {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "ma_phieu_kho")
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "loai_phieu", nullable = false, length = 20)
    private StockDocumentType type;

    @Column(name = "thoi_gian", nullable = false)
    private LocalDateTime createdAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "nguoi_tao")
    private AppUser createdBy;

    @Column(name = "ghi_chu", length = 500)
    private String note;

    // Giá trị theo giá vốn: xuất kho là số tiền hàng đã xuất; kiểm kho là chênh lệch (âm = hao hụt)
    @Column(name = "tong_gia_tri", nullable = false)
    private Double totalValue = 0.0;

    @OneToMany(mappedBy = "document", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<ChiTietPhieuKho> lines = new ArrayList<>();

    public Long getId() {
        return id;
    }

    public StockDocumentType getType() {
        return type;
    }

    public void setType(StockDocumentType type) {
        this.type = type;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public AppUser getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(AppUser createdBy) {
        this.createdBy = createdBy;
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }

    public Double getTotalValue() {
        return totalValue;
    }

    public void setTotalValue(Double totalValue) {
        this.totalValue = totalValue;
    }

    public List<ChiTietPhieuKho> getLines() {
        return lines;
    }

    public int getTotalQuantity() {
        return lines.stream().mapToInt(line -> Math.abs(line.getQuantityChange())).sum();
    }
}

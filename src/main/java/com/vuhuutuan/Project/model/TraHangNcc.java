package com.vuhuutuan.Project.model;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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

/** Phiếu trả hàng cho nhà cung cấp: trừ kho đúng lô đã nhập và trừ vào tiền còn nợ nhà cung cấp. */
@Entity
@Table(name = "tra_hang_ncc")
public class TraHangNcc {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "ma_phieu")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ma_nha_cung_cap", nullable = false)
    private Supplier supplier;

    @Column(name = "thoi_gian", nullable = false)
    private LocalDateTime createdAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "nguoi_tao", nullable = false)
    private AppUser createdBy;

    @Column(name = "ly_do", nullable = false, length = 500)
    private String reason;

    @Column(name = "tong_tien", nullable = false)
    private Double total;

    @OneToMany(mappedBy = "document", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    private List<ChiTietTraHangNcc> lines = new ArrayList<>();

    public Long getId() { return id; }
    public Supplier getSupplier() { return supplier; }
    public void setSupplier(Supplier supplier) { this.supplier = supplier; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public AppUser getCreatedBy() { return createdBy; }
    public void setCreatedBy(AppUser createdBy) { this.createdBy = createdBy; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public Double getTotal() { return total; }
    public void setTotal(Double total) { this.total = total; }
    public List<ChiTietTraHangNcc> getLines() { return lines; }
}

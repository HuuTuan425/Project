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

/** Phiếu trả hàng: khách trả lại một phần hoặc toàn bộ hàng của một hóa đơn đã thanh toán. */
@Entity
@Table(name = "tra_hang")
public class TraHang {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "ma_tra_hang")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ma_hoa_don", nullable = false)
    private HoaDon invoice;

    @Column(name = "thoi_gian", nullable = false)
    private LocalDateTime createdAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "nguoi_tao", nullable = false)
    private AppUser createdBy;

    @Column(name = "ly_do", nullable = false, length = 500)
    private String reason;

    @Column(name = "tong_tien_hoan", nullable = false)
    private Double refundTotal;

    @Enumerated(EnumType.STRING)
    @Column(name = "phuong_thuc_hoan", nullable = false, length = 20)
    private PaymentMethod refundMethod;

    @Column(name = "diem_thu_hoi", nullable = false)
    private Integer pointsRevoked = 0;

    /** Hóa đơn hàng mới khi khách đổi hàng; để trống nếu khách chỉ trả lại. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ma_hoa_don_doi")
    private HoaDon exchangeInvoice;

    /** Phần tiền hoàn được trừ vào nợ của khách, không trả bằng tiền. */
    @Column(name = "tru_no")
    private Double truNo;

    /** Quản lý đã duyệt tại quầy; để trống nếu quản lý tự lập phiếu hoặc cửa hàng không bật duyệt. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "nguoi_duyet")
    private AppUser approvedBy;

    public AppUser getApprovedBy() { return approvedBy; }
    public void setApprovedBy(AppUser approvedBy) { this.approvedBy = approvedBy; }

    public double getTruNo() { return truNo == null ? 0 : truNo; }
    public void setTruNo(double amount) { this.truNo = amount > 0 ? amount : null; }

    /** Tiền thực trả lại cho khách sau khi trừ nợ. */
    public double getPaidOut() { return Math.max(0, (refundTotal == null ? 0 : refundTotal) - getTruNo()); }

    public HoaDon getExchangeInvoice() { return exchangeInvoice; }
    public void setExchangeInvoice(HoaDon exchangeInvoice) { this.exchangeInvoice = exchangeInvoice; }

    @OneToMany(mappedBy = "traHang", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    private List<ChiTietTraHang> lines = new ArrayList<>();

    public Long getId() { return id; }
    public HoaDon getInvoice() { return invoice; }
    public void setInvoice(HoaDon invoice) { this.invoice = invoice; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public AppUser getCreatedBy() { return createdBy; }
    public void setCreatedBy(AppUser createdBy) { this.createdBy = createdBy; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public Double getRefundTotal() { return refundTotal; }
    public void setRefundTotal(Double refundTotal) { this.refundTotal = refundTotal; }
    public PaymentMethod getRefundMethod() { return refundMethod; }
    public void setRefundMethod(PaymentMethod refundMethod) { this.refundMethod = refundMethod; }
    public Integer getPointsRevoked() { return pointsRevoked; }
    public void setPointsRevoked(Integer pointsRevoked) { this.pointsRevoked = pointsRevoked; }
    public List<ChiTietTraHang> getLines() { return lines; }

    public int getTotalQuantity() {
        return lines.stream().mapToInt(ChiTietTraHang::getQuantity).sum();
    }
}

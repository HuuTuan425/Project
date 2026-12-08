package com.vuhuutuan.Project.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "chi_tiet_tra_hang")
public class ChiTietTraHang {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ma_tra_hang", nullable = false)
    private TraHang traHang;

    /** Dòng hóa đơn gốc (gắn với lô hàng đã xuất), để biết còn được trả bao nhiêu. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ma_chi_tiet_hoa_don", nullable = false)
    private ChiTietHoaDon invoiceLine;

    @ManyToOne
    @JoinColumn(name = "ma_mat_hang", nullable = false)
    private MatHang product;

    @Column(name = "so_luong", nullable = false)
    private Integer quantity;

    @Column(name = "don_gia", nullable = false)
    private Double unitPrice;

    @Column(name = "tien_hoan", nullable = false)
    private Double refundAmount;

    public Long getId() { return id; }
    public TraHang getTraHang() { return traHang; }
    public void setTraHang(TraHang traHang) { this.traHang = traHang; }
    public ChiTietHoaDon getInvoiceLine() { return invoiceLine; }
    public void setInvoiceLine(ChiTietHoaDon invoiceLine) { this.invoiceLine = invoiceLine; }
    public MatHang getProduct() { return product; }
    public void setProduct(MatHang product) { this.product = product; }
    public Integer getQuantity() { return quantity; }
    public void setQuantity(Integer quantity) { this.quantity = quantity; }
    public Double getUnitPrice() { return unitPrice; }
    public void setUnitPrice(Double unitPrice) { this.unitPrice = unitPrice; }
    public Double getRefundAmount() { return refundAmount; }
    public void setRefundAmount(Double refundAmount) { this.refundAmount = refundAmount; }
}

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

/** Một lô hàng trong phiếu trả nhà cung cấp. Số lượng theo đơn vị lưu kho (gam với hàng cân ký). */
@Entity
@Table(name = "chi_tiet_tra_hang_ncc")
public class ChiTietTraHangNcc {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ma_phieu", nullable = false)
    private TraHangNcc document;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ma_lo_hang", nullable = false)
    private ProductBatch batch;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ma_mat_hang", nullable = false)
    private MatHang product;

    @Column(name = "so_luong", nullable = false)
    private Integer quantity;

    @Column(name = "gia_nhap", nullable = false)
    private Double unitCost;

    @Column(name = "thanh_tien", nullable = false)
    private Double amount;

    protected ChiTietTraHangNcc() {
    }

    public ChiTietTraHangNcc(TraHangNcc document, ProductBatch batch, MatHang product, int quantity, double amount) {
        this.document = document;
        this.batch = batch;
        this.product = product;
        this.quantity = quantity;
        this.unitCost = batch.getUnitCost();
        this.amount = amount;
    }

    public Long getId() { return id; }
    public ProductBatch getBatch() { return batch; }
    public MatHang getProduct() { return product; }
    public Integer getQuantity() { return quantity; }
    public Double getUnitCost() { return unitCost; }
    public Double getAmount() { return amount; }
}

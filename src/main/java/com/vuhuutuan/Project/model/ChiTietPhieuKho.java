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

/** Một dòng mặt hàng trong phiếu kho. */
@Entity
@Table(name = "chi_tiet_phieu_kho")
public class ChiTietPhieuKho {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "ma_chi_tiet")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ma_phieu_kho", nullable = false)
    private PhieuKho document;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ma_mat_hang", nullable = false)
    private MatHang product;

    // Kiểm kho: tồn trên hệ thống và số đếm thực tế; xuất kho: để trống
    @Column(name = "so_luong_he_thong")
    private Integer systemQuantity;

    @Column(name = "so_luong_thuc_te")
    private Integer actualQuantity;

    // Số lượng thay đổi: âm là giảm tồn kho, dương là tăng
    @Column(name = "so_luong_thay_doi", nullable = false)
    private Integer quantityChange;

    @Column(name = "gia_tri", nullable = false)
    private Double value = 0.0;

    public Long getId() {
        return id;
    }

    public PhieuKho getDocument() {
        return document;
    }

    public void setDocument(PhieuKho document) {
        this.document = document;
    }

    public MatHang getProduct() {
        return product;
    }

    public void setProduct(MatHang product) {
        this.product = product;
    }

    public Integer getSystemQuantity() {
        return systemQuantity;
    }

    public void setSystemQuantity(Integer systemQuantity) {
        this.systemQuantity = systemQuantity;
    }

    public Integer getActualQuantity() {
        return actualQuantity;
    }

    public void setActualQuantity(Integer actualQuantity) {
        this.actualQuantity = actualQuantity;
    }

    public Integer getQuantityChange() {
        return quantityChange;
    }

    public void setQuantityChange(Integer quantityChange) {
        this.quantityChange = quantityChange;
    }

    public Double getValue() {
        return value;
    }

    public void setValue(Double value) {
        this.value = value;
    }
}

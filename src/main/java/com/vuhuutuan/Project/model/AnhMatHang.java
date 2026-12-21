package com.vuhuutuan.Project.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/** Ảnh của mặt hàng; để riêng bảng để danh sách mặt hàng không phải tải dữ liệu ảnh. */
@Entity
@Table(name = "anh_mat_hang")
public class AnhMatHang {
    @Id
    @Column(name = "ma_mat_hang")
    private Long productId;

    @Column(name = "du_lieu", nullable = false)
    private byte[] data;

    @Column(name = "cap_nhat", nullable = false)
    private LocalDateTime updatedAt;

    public Long getProductId() { return productId; }
    public void setProductId(Long productId) { this.productId = productId; }
    public byte[] getData() { return data; }
    public void setData(byte[] data) { this.data = data; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}

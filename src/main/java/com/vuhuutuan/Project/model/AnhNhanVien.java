package com.vuhuutuan.Project.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/** Ảnh của nhân viên; để riêng bảng vì tài khoản được đọc lại ở mọi lần mở trang. */
@Entity
@Table(name = "anh_nhan_vien")
public class AnhNhanVien {
    @Id
    @Column(name = "ma_tai_khoan")
    private Long userId;

    @Column(name = "du_lieu", nullable = false)
    private byte[] data;

    @Column(name = "cap_nhat", nullable = false)
    private LocalDateTime updatedAt;

    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public byte[] getData() { return data; }
    public void setData(byte[] data) { this.data = data; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}

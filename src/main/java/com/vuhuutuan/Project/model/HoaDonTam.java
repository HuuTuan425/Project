package com.vuhuutuan.Project.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/** Giỏ hàng thu ngân tạm giữ để phục vụ khách khác trước. Chưa trừ kho, chưa tính doanh thu. */
@Entity
@Table(name = "hoa_don_tam")
public class HoaDonTam {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "ma_hoa_don_tam")
    private Long id;

    @Column(name = "ten_dang_nhap", nullable = false, length = 50)
    private String username;

    @Column(name = "ghi_chu", length = 100)
    private String note;

    @Column(name = "du_lieu", nullable = false)
    private String data;

    @Column(name = "so_mat_hang", nullable = false)
    private int lineCount;

    @Column(name = "tam_tinh", nullable = false)
    private double total;

    @Column(name = "thoi_gian", nullable = false)
    private LocalDateTime createdAt;

    public Long getId() { return id; }
    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }
    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }
    public String getData() { return data; }
    public void setData(String data) { this.data = data; }
    public int getLineCount() { return lineCount; }
    public void setLineCount(int lineCount) { this.lineCount = lineCount; }
    public double getTotal() { return total; }
    public void setTotal(double total) { this.total = total; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}

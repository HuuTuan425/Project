package com.vuhuutuan.Project.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

/** Một dòng nhật ký thao tác: ai làm gì, lúc nào, trên đối tượng nào. */
@Entity
@Table(name = "nhat_ky")
public class NhatKy {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "ma_nhat_ky")
    private Long id;

    @Column(name = "thoi_gian", nullable = false)
    private LocalDateTime time;

    @Column(name = "ma_tai_khoan")
    private Long userId;

    @Column(name = "ten_dang_nhap", length = 50)
    private String username;

    @Column(name = "hanh_dong", nullable = false, length = 50)
    private String action;

    @Column(name = "doi_tuong", length = 100)
    private String target;

    @Column(name = "chi_tiet", length = 1000)
    private String detail;

    public Long getId() { return id; }
    public LocalDateTime getTime() { return time; }
    public void setTime(LocalDateTime time) { this.time = time; }
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }
    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }
    public String getTarget() { return target; }
    public void setTarget(String target) { this.target = target; }
    public String getDetail() { return detail; }
    public void setDetail(String detail) { this.detail = detail; }
}

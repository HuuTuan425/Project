package com.vuhuutuan.Project.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/** Một dòng nhật ký: ai đã làm thao tác gì, ở chức năng nào, vào lúc nào. */
@Entity
@Table(name = "nhat_ky_thao_tac")
public class AuditLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "thoi_gian", nullable = false)
    private LocalDateTime time;

    @Column(name = "ten_dang_nhap", nullable = false, length = 50)
    private String username;

    @Column(name = "chuc_nang", nullable = false, length = 60)
    private String module;

    @Column(name = "noi_dung", nullable = false, length = 500)
    private String description;

    @Column(name = "duong_dan", length = 255)
    private String path;

    public Long getId() {
        return id;
    }

    public LocalDateTime getTime() {
        return time;
    }

    public void setTime(LocalDateTime time) {
        this.time = time;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getModule() {
        return module;
    }

    public void setModule(String module) {
        this.module = module;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getPath() {
        return path;
    }

    public void setPath(String path) {
        this.path = path;
    }
}

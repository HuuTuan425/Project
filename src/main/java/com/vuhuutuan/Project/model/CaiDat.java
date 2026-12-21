package com.vuhuutuan.Project.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/** Một mục cài đặt cửa hàng, lưu theo cặp khóa và giá trị. */
@Entity
@Table(name = "cai_dat")
public class CaiDat {
    @Id
    @Column(name = "khoa", length = 50)
    private String key;

    @Column(name = "gia_tri", length = 500)
    private String value;

    @Column(name = "cap_nhat", nullable = false)
    private LocalDateTime updatedAt;

    protected CaiDat() {
    }

    public CaiDat(String key, String value) {
        this.key = key;
        this.value = value;
        this.updatedAt = LocalDateTime.now();
    }

    public String getKey() { return key; }
    public String getValue() { return value; }
}

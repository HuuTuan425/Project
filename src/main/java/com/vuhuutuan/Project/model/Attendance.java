package com.vuhuutuan.Project.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** Một lần chấm công: giờ vào và giờ ra của nhân viên. */
@Entity
@Table(name = "cham_cong")
public class Attendance {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "ma_cham_cong")
    private Long id;

    @Column(name = "ma_tai_khoan", nullable = false)
    private Long accountId;

    @Column(name = "ngay", nullable = false)
    private LocalDate workDate;

    @Column(name = "gio_vao", nullable = false)
    private LocalDateTime checkIn;

    @Column(name = "gio_ra")
    private LocalDateTime checkOut;

    @Column(name = "ghi_chu", length = 255)
    private String note;

    public Long getId() {
        return id;
    }

    public Long getAccountId() {
        return accountId;
    }

    public void setAccountId(Long accountId) {
        this.accountId = accountId;
    }

    public LocalDate getWorkDate() {
        return workDate;
    }

    public void setWorkDate(LocalDate workDate) {
        this.workDate = workDate;
    }

    public LocalDateTime getCheckIn() {
        return checkIn;
    }

    public void setCheckIn(LocalDateTime checkIn) {
        this.checkIn = checkIn;
    }

    public LocalDateTime getCheckOut() {
        return checkOut;
    }

    public void setCheckOut(LocalDateTime checkOut) {
        this.checkOut = checkOut;
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }

    /** Số giờ làm (làm tròn 2 chữ số); 0 nếu chưa ra ca. */
    public double getHours() {
        if (checkIn == null || checkOut == null || !checkOut.isAfter(checkIn)) {
            return 0;
        }
        return Math.round(Duration.between(checkIn, checkOut).toMinutes() / 60.0 * 100) / 100.0;
    }
}

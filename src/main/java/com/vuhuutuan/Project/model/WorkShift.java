package com.vuhuutuan.Project.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Duration;
import java.time.LocalTime;

/** Ca làm việc (ca sáng, ca chiều...). */
@Entity
@Table(name = "ca_lam_viec")
public class WorkShift {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "ma_ca")
    private Long id;

    @Column(name = "ten_ca", nullable = false, length = 50)
    private String name;

    @Column(name = "gio_bat_dau", nullable = false)
    private LocalTime startTime;

    @Column(name = "gio_ket_thuc", nullable = false)
    private LocalTime endTime;

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public LocalTime getStartTime() {
        return startTime;
    }

    public void setStartTime(LocalTime startTime) {
        this.startTime = startTime;
    }

    public LocalTime getEndTime() {
        return endTime;
    }

    public void setEndTime(LocalTime endTime) {
        this.endTime = endTime;
    }

    public double getHours() {
        long minutes = Duration.between(startTime, endTime).toMinutes();
        if (minutes <= 0) {
            minutes += 24 * 60;
        }
        return minutes / 60.0;
    }

    public String getLabel() {
        return name + " (" + startTime + " - " + endTime + ")";
    }
}

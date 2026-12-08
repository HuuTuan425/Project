package com.vuhuutuan.Project.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Thiết lập lương và hoa hồng của một nhân viên (mỗi tài khoản một dòng). */
@Entity
@Table(name = "nhan_vien_luong")
public class EmployeeSalary {
    @Id
    @Column(name = "ma_tai_khoan")
    private Long accountId;

    @Enumerated(EnumType.STRING)
    @Column(name = "loai_luong", nullable = false, length = 20)
    private SalaryType salaryType = SalaryType.THEO_GIO;

    @Column(name = "muc_luong", nullable = false)
    private Double salaryAmount = 0.0;

    // Phần trăm hoa hồng trên doanh thu hóa đơn do nhân viên lập (ví dụ 1.5 = 1,5%)
    @Column(name = "ty_le_hoa_hong", nullable = false)
    private Double commissionRate = 0.0;

    public Long getAccountId() {
        return accountId;
    }

    public void setAccountId(Long accountId) {
        this.accountId = accountId;
    }

    public SalaryType getSalaryType() {
        return salaryType;
    }

    public void setSalaryType(SalaryType salaryType) {
        this.salaryType = salaryType;
    }

    public Double getSalaryAmount() {
        return salaryAmount;
    }

    public void setSalaryAmount(Double salaryAmount) {
        this.salaryAmount = salaryAmount;
    }

    public Double getCommissionRate() {
        return commissionRate;
    }

    public void setCommissionRate(Double commissionRate) {
        this.commissionRate = commissionRate;
    }
}

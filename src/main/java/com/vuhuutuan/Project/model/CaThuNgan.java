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

import java.time.LocalDateTime;

/** Ca thu ngân: mở ca với tiền lẻ đầu ca, cuối ca đếm tiền trong két và đối chiếu với số hệ thống tính. */
@Entity
@Table(name = "ca_thu_ngan")
public class CaThuNgan {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "ma_ca_thu_ngan")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ma_thu_ngan", nullable = false)
    private AppUser cashier;

    @Column(name = "mo_luc", nullable = false)
    private LocalDateTime openedAt;

    @Column(name = "dong_luc")
    private LocalDateTime closedAt;

    @Column(name = "tien_dau_ca", nullable = false)
    private Double openingCash;

    @Column(name = "so_hoa_don")
    private Integer invoiceCount;

    @Column(name = "doanh_thu")
    private Double revenue;

    @Column(name = "tien_mat_ban")
    private Double cashSales;

    @Column(name = "tien_khong_dung_tien_mat")
    private Double nonCashSales;

    @Column(name = "so_phieu_tra")
    private Integer returnCount;

    @Column(name = "tien_mat_hoan")
    private Double cashRefunds;

    @Column(name = "tien_mat_du_kien")
    private Double expectedCash;

    @Column(name = "tien_mat_thuc_te")
    private Double countedCash;

    @Column(name = "chenh_lech")
    private Double difference;

    @Column(name = "ghi_chu", length = 500)
    private String note;

    public boolean isOpen() {
        return closedAt == null;
    }

    public Long getId() { return id; }
    public AppUser getCashier() { return cashier; }
    public void setCashier(AppUser cashier) { this.cashier = cashier; }
    public LocalDateTime getOpenedAt() { return openedAt; }
    public void setOpenedAt(LocalDateTime openedAt) { this.openedAt = openedAt; }
    public LocalDateTime getClosedAt() { return closedAt; }
    public void setClosedAt(LocalDateTime closedAt) { this.closedAt = closedAt; }
    public Double getOpeningCash() { return openingCash; }
    public void setOpeningCash(Double openingCash) { this.openingCash = openingCash; }
    public Integer getInvoiceCount() { return invoiceCount; }
    public void setInvoiceCount(Integer invoiceCount) { this.invoiceCount = invoiceCount; }
    public Double getRevenue() { return revenue; }
    public void setRevenue(Double revenue) { this.revenue = revenue; }
    public Double getCashSales() { return cashSales; }
    public void setCashSales(Double cashSales) { this.cashSales = cashSales; }
    public Double getNonCashSales() { return nonCashSales; }
    public void setNonCashSales(Double nonCashSales) { this.nonCashSales = nonCashSales; }
    public Integer getReturnCount() { return returnCount; }
    public void setReturnCount(Integer returnCount) { this.returnCount = returnCount; }
    public Double getCashRefunds() { return cashRefunds; }
    public void setCashRefunds(Double cashRefunds) { this.cashRefunds = cashRefunds; }
    public Double getExpectedCash() { return expectedCash; }
    public void setExpectedCash(Double expectedCash) { this.expectedCash = expectedCash; }
    public Double getCountedCash() { return countedCash; }
    public void setCountedCash(Double countedCash) { this.countedCash = countedCash; }
    public Double getDifference() { return difference; }
    public void setDifference(Double difference) { this.difference = difference; }
    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }
}

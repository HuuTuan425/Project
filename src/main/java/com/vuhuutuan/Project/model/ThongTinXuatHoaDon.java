package com.vuhuutuan.Project.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/** Thông tin người mua khi khách cần hóa đơn VAT, và số hóa đơn điện tử sau khi đã phát hành. */
@Entity
@Table(name = "thong_tin_xuat_hoa_don")
public class ThongTinXuatHoaDon {
    @Id
    @Column(name = "ma_hoa_don")
    private Long invoiceId;

    @Column(name = "ten_don_vi", length = 255)
    private String companyName;

    @Column(name = "ma_so_thue", length = 20)
    private String taxCode;

    @Column(name = "dia_chi", length = 255)
    private String address;

    @Column(name = "email", length = 150)
    private String email;

    @Column(name = "so_hoa_don_dien_tu", length = 50)
    private String issuedNumber;

    @Column(name = "cap_nhat", nullable = false)
    private LocalDateTime updatedAt;

    public Long getInvoiceId() { return invoiceId; }
    public void setInvoiceId(Long invoiceId) { this.invoiceId = invoiceId; }
    public String getCompanyName() { return companyName; }
    public void setCompanyName(String companyName) { this.companyName = companyName; }
    public String getTaxCode() { return taxCode; }
    public void setTaxCode(String taxCode) { this.taxCode = taxCode; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getIssuedNumber() { return issuedNumber; }
    public void setIssuedNumber(String issuedNumber) { this.issuedNumber = issuedNumber; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}

package com.vuhuutuan.Project.controller;

import java.math.BigDecimal;
import java.time.LocalDate;

public class PurchaseOrderLineForm {
    private Long productId;
    /** Số lượng theo đơn vị đang chọn: kg với hàng cân ký, số thùng khi chọn đơn vị lớn. */
    private BigDecimal quantity;
    /** "lon" khi đặt theo đơn vị lớn (thùng, hộp...). */
    private String unit;
    private Double unitCost;
    private LocalDate manufactureDate;
    private LocalDate expiryDate;

    public Long getProductId() {
        return productId;
    }

    public void setProductId(Long productId) {
        this.productId = productId;
    }

    public BigDecimal getQuantity() {
        return quantity;
    }

    public void setQuantity(BigDecimal quantity) {
        this.quantity = quantity;
    }

    public String getUnit() {
        return unit;
    }

    public void setUnit(String unit) {
        this.unit = unit;
    }

    public boolean isBulkUnit() {
        return "lon".equals(unit);
    }

    public Double getUnitCost() {
        return unitCost;
    }

    public void setUnitCost(Double unitCost) {
        this.unitCost = unitCost;
    }

    public LocalDate getManufactureDate() {
        return manufactureDate;
    }

    public void setManufactureDate(LocalDate manufactureDate) {
        this.manufactureDate = manufactureDate;
    }

    public LocalDate getExpiryDate() {
        return expiryDate;
    }

    public void setExpiryDate(LocalDate expiryDate) {
        this.expiryDate = expiryDate;
    }
}

package com.vuhuutuan.Project.controller;

import java.math.BigDecimal;

public class InvoiceLineForm {
    private Long productId;
    /** Số lượng theo đơn vị đang chọn: số nguyên, hoặc số kg (có thể lẻ) với hàng cân ký. */
    private BigDecimal quantity;
    /** "lon" khi bán theo đơn vị lớn (ví dụ thùng); để trống là bán lẻ. */
    private String unit;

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
}

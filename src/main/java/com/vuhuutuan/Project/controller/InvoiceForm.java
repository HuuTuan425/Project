package com.vuhuutuan.Project.controller;

import java.util.ArrayList;
import java.util.List;

public class InvoiceForm {
    private Long customerId;
    private List<InvoiceLineForm> lines = new ArrayList<>();
    private Integer pointsToRedeem = 0;
    private com.vuhuutuan.Project.model.PaymentMethod paymentMethod;
    private Double cashTendered;
    private boolean nonCashPaymentConfirmed;
    /** Mã giảm giá khách đưa (không bắt buộc). */
    private String voucherCode;

    /** Khách trả nhiều cách hoặc mua nợ: phần chuyển khoản và phần ghi nợ, còn lại là tiền mặt. */
    private boolean splitPayment;
    private Double transferAmount;
    private Double debtAmount;

    public boolean isSplitPayment() {
        return splitPayment;
    }

    public void setSplitPayment(boolean splitPayment) {
        this.splitPayment = splitPayment;
    }

    public Double getTransferAmount() {
        return transferAmount;
    }

    public void setTransferAmount(Double transferAmount) {
        this.transferAmount = transferAmount;
    }

    public Double getDebtAmount() {
        return debtAmount;
    }

    public void setDebtAmount(Double debtAmount) {
        this.debtAmount = debtAmount;
    }

    public String getVoucherCode() {
        return voucherCode;
    }

    public void setVoucherCode(String voucherCode) {
        this.voucherCode = voucherCode;
    }

    public Long getCustomerId() {
        return customerId;
    }

    public void setCustomerId(Long customerId) {
        this.customerId = customerId;
    }

    public List<InvoiceLineForm> getLines() {
        return lines;
    }

    public void setLines(List<InvoiceLineForm> lines) {
        this.lines = lines;
    }

    public Integer getPointsToRedeem() {
        return pointsToRedeem;
    }

    public void setPointsToRedeem(Integer pointsToRedeem) {
        this.pointsToRedeem = pointsToRedeem;
    }

    public com.vuhuutuan.Project.model.PaymentMethod getPaymentMethod() {
        return paymentMethod;
    }

    public void setPaymentMethod(com.vuhuutuan.Project.model.PaymentMethod paymentMethod) {
        this.paymentMethod = paymentMethod;
    }

    public Double getCashTendered() {
        return cashTendered;
    }

    public void setCashTendered(Double cashTendered) {
        this.cashTendered = cashTendered;
    }

    public boolean isNonCashPaymentConfirmed() {
        return nonCashPaymentConfirmed;
    }

    public void setNonCashPaymentConfirmed(boolean nonCashPaymentConfirmed) {
        this.nonCashPaymentConfirmed = nonCashPaymentConfirmed;
    }
}

package com.vuhuutuan.Project.model;

/** Hình thức trả lương. */
public enum SalaryType {
    THEO_GIO("Theo giờ", "đ/giờ"),
    THEO_THANG("Theo tháng", "đ/tháng");

    private final String displayName;
    private final String unit;

    SalaryType(String displayName, String unit) {
        this.displayName = displayName;
        this.unit = unit;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getUnit() {
        return unit;
    }
}

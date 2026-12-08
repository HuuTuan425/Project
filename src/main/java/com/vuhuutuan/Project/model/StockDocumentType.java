package com.vuhuutuan.Project.model;

/** Loại phiếu kho: kiểm kho, xuất hủy, xuất dùng nội bộ. */
public enum StockDocumentType {
    KIEM_KHO("Kiểm kho", "kiem-kho"),
    XUAT_HUY("Xuất hủy", "xuat-huy"),
    XUAT_NOI_BO("Xuất dùng nội bộ", "xuat-noi-bo");

    private final String displayName;
    private final String slug;

    StockDocumentType(String displayName, String slug) {
        this.displayName = displayName;
        this.slug = slug;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getSlug() {
        return slug;
    }

    public static StockDocumentType fromSlug(String slug) {
        for (StockDocumentType type : values()) {
            if (type.slug.equals(slug)) {
                return type;
            }
        }
        return null;
    }
}

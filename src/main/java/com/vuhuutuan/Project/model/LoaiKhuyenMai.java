package com.vuhuutuan.Project.model;

/** Các kiểu khuyến mãi siêu thị hay dùng. */
public enum LoaiKhuyenMai {
    MUA_TANG("Mua X tặng Y", "Ví dụ mua 2 tặng 1: khách lấy 3 sản phẩm, trả tiền 2."),
    COMBO("Combo giảm tiền", "Mua kèm 2 mặt hàng, mỗi cặp được giảm một số tiền."),
    GIAM_PHAN_TRAM("Giảm % hóa đơn", "Giảm theo phần trăm tổng tiền hàng, có thể đặt mức giảm tối đa."),
    GIAM_TIEN("Giảm tiền hóa đơn", "Giảm một số tiền cố định khi hóa đơn đạt giá trị tối thiểu.");

    private final String displayName;
    private final String description;

    LoaiKhuyenMai(String displayName, String description) {
        this.displayName = displayName;
        this.description = description;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getDescription() {
        return description;
    }

    /** Khuyến mãi tính trên cả hóa đơn (mỗi hóa đơn chỉ áp dụng một loại này). */
    public boolean isTheoHoaDon() {
        return this == GIAM_PHAN_TRAM || this == GIAM_TIEN;
    }
}

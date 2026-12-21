package com.vuhuutuan.Project.model;

/** Các khoản thu chi ngoài bán hàng. Tiền trả nhà cung cấp không ghi ở đây vì đã nằm trong giá vốn. */
public enum NhomThuChi {
    MAT_BANG("Thuê mặt bằng", false, true, false),
    DIEN_NUOC("Điện, nước, internet", false, true, true),
    LUONG("Lương nhân viên", false, true, false),
    VAN_CHUYEN("Vận chuyển, giao hàng", false, true, true),
    SUA_CHUA("Sửa chữa, mua dụng cụ", false, true, true),
    QUANG_CAO("Quảng cáo", false, true, false),
    THUE_PHI("Thuế, lệ phí", false, true, false),
    CHI_KHAC("Chi khác", false, true, true),
    RUT_KET("Rút tiền khỏi két", false, false, true),
    THU_KHAC("Thu khác", true, true, true),
    THEM_KET("Thêm tiền vào két", true, false, true);

    private final String displayName;
    private final boolean income;
    private final boolean affectsProfit;
    private final boolean allowedAtTill;

    NhomThuChi(String displayName, boolean income, boolean affectsProfit, boolean allowedAtTill) {
        this.displayName = displayName;
        this.income = income;
        this.affectsProfit = affectsProfit;
        this.allowedAtTill = allowedAtTill;
    }

    public String getDisplayName() { return displayName; }

    /** true: khoản thu; false: khoản chi. */
    public boolean isIncome() { return income; }

    /** Rút tiền két và thêm tiền vào két chỉ là chuyển tiền, không làm thay đổi lợi nhuận. */
    public boolean isAffectsProfit() { return affectsProfit; }

    /** Thu ngân được tự ghi tại quầy. */
    public boolean isAllowedAtTill() { return allowedAtTill; }
}

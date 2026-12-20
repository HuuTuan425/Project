package com.vuhuutuan.Project.model;

public enum SupplierProposalStatus {
    PENDING("Chờ duyệt"),
    APPROVED("Đã duyệt"),
    REJECTED("Đã từ chối");

    private final String displayName;

    SupplierProposalStatus(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}

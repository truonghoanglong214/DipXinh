package com.dipxinh.identity.api;

public enum ShopRoleCode {
    OWNER(3, "Chủ cửa hàng"),
    MANAGER(2, "Quản lý"),
    STAFF(1, "Nhân viên");

    private final int level;
    private final String displayName;

    ShopRoleCode(int level, String displayName) {
        this.level = level;
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }

    public boolean hasAtLeast(ShopRoleCode minimumRole) {
        return this.level >= minimumRole.level;
    }
}

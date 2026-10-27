package com.yourname.radaraddon.guidance.aam;

/**
 * 红外发射回执。非空引用或仍存活都不算成功，必须入世界且未移除且已绑定。
 */
public final class IrLaunchReceipt {
    public final boolean added;
    public final boolean present;
    public final boolean removed;
    public final boolean bound;

    public IrLaunchReceipt(boolean added, boolean present, boolean removed, boolean bound) {
        this.added = added;
        this.present = present;
        this.removed = removed;
        this.bound = bound;
    }

    public boolean committed() {
        return added && present && !removed && bound;
    }
}

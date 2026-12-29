package com.yourname.radaraddon.tank;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** In selector order. All speeds are blocks per tick. */
public enum TankAmmoKind {
    APFSDS(16.5, false), HEATFS(11.5, true), HEFRAG(9.5, true), ATGM(5.8, true);

    private final double speed;
    private final boolean explosive;
    TankAmmoKind(double speed, boolean explosive) {
        this.speed = speed;
        this.explosive = explosive;
    }

    public boolean allowed(int caliber) {
        return caliber == 125 || this != ATGM && (caliber == 105 || caliber == 120);
    }

    public boolean explosionFlash() { return explosive; }
    public boolean explosionSfx() { return explosive; }
    public double speed() { return speed; }

    public Item item() {
        return switch (this) {
            case APFSDS -> TankContent.APFSDS.get();
            case HEATFS -> TankContent.HEATFS.get();
            case HEFRAG -> TankContent.HEFRAG.get();
            case ATGM -> TankContent.ATGM.get();
        };
    }

    public static TankAmmoKind of(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        Item item = stack.getItem();
        if (item == TankContent.APFSDS.get()) return APFSDS;
        if (item == TankContent.HEATFS.get()) return HEATFS;
        if (item == TankContent.HEFRAG.get()) return HEFRAG;
        if (item == TankContent.ATGM.get()) return ATGM;
        return null;
    }
}

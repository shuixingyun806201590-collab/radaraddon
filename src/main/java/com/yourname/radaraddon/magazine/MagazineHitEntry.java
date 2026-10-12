package com.yourname.radaraddon.magazine;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

/** 弹药库世界盒缓存。必须独立顶层类，禁止 {@code MagazineHitIndex$Entry}。 */
public final class MagazineHitEntry {
    public final BlockPos controller;
    public AABB worldBox;
    public AABB queryBox;
    public long touchTick;

    public MagazineHitEntry(BlockPos controller) {
        this.controller = controller.immutable();
    }
}

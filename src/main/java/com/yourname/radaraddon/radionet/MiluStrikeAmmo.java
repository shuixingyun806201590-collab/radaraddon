package com.yourname.radaraddon.radionet;

import net.minecraft.world.entity.EntityType;

import java.util.function.Supplier;

/**
 * 米露支援弹种。顶层类，禁止做成 EventBus / Overlay 内部 record。
 */
public final class MiluStrikeAmmo {

    public final byte id;
    public final byte kind;
    public final String zh;
    public final int cost;
    public final boolean laser;
    public final Supplier<? extends EntityType<?>> type;

    public MiluStrikeAmmo(byte id, byte kind, String zh, int cost, boolean laser, Supplier<? extends EntityType<?>> type) {
        this.id = id;
        this.kind = kind;
        this.zh = zh == null ? "" : zh;
        if (cost <= 0) throw new IllegalArgumentException("Invalid support price");
        this.cost = cost;
        this.laser = laser;
        this.type = type;
    }
}

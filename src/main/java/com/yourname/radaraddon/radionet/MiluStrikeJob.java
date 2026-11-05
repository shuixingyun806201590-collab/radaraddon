package com.yourname.radaraddon.radionet;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * 米露在途弹幕。顶层类，禁止做成 EventBus 内部 record。
 */
public final class MiluStrikeJob {

    public final UUID player;
    public final ResourceKey<Level> dim;
    public final BlockPos radio;
    public final byte kind;
    public final byte ammo;
    public final boolean grief;
    public final int iff;
    public final double scatterM;
    public final int firstCost;
    public Vec3 origin;
    public Vec3 aim;
    public boolean holding;
    public double sheafYaw;
    public int volleysLeft;
    public int roundsLeft;
    public long nextTick;
    public boolean waitingInbound;
    public int audioVolleysLeft;
    public long nextAudioTick;
    /** 本任务开的"不破坏"窗口；退款时撤销（PL-014 S2）。 */
    public MiluStrikeZone zone;

    public MiluStrikeJob(UUID player, ResourceKey<Level> dim, BlockPos radio, byte kind, byte ammo,
                         int volleys, boolean grief, Vec3 origin, Vec3 aim, int iff, double scatterM,
                         double sheafYaw, long nextTick, int rounds, boolean holding, int firstCost) {
        this.player = player;
        this.dim = dim;
        this.radio = radio == null ? BlockPos.ZERO : radio.immutable();
        this.kind = kind;
        this.ammo = ammo;
        this.volleysLeft = volleys;
        this.grief = grief;
        this.origin = origin == null ? Vec3.ZERO : origin;
        this.aim = aim == null ? Vec3.ZERO : aim;
        this.iff = iff;
        this.scatterM = Math.max(0.0, scatterM);
        this.sheafYaw = sheafYaw;
        this.nextTick = nextTick;
        this.roundsLeft = rounds;
        this.holding = holding;
        this.firstCost = Math.max(0, firstCost);
    }
}

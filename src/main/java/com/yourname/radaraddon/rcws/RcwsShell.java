package com.yourname.radaraddon.rcws;

import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** 一发在飞的机炮弹。独立顶层类，给飞行表用。 */
public final class RcwsShell {

    public Vec3 pos;
    public Vec3 vel;
    public int age;
    public boolean prox;
    public boolean inBand;
    public double best = 99.0;
    public long ownShip;
    public long learnShot;
    public UUID owner;
    public String levelKey;

    public RcwsShell(Vec3 pos, Vec3 vel, boolean prox, long ownShip, UUID owner) {
        this.pos = pos;
        this.vel = vel;
        this.prox = prox;
        this.ownShip = ownShip;
        this.owner = owner;
    }
}

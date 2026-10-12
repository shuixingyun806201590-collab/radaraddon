package com.yourname.radaraddon.navalfc;

import net.minecraft.world.phys.Vec3;

/** 炮组解算结果。顶层类，禁止做成 SlewBridgeInner 内部类（tick 路径 CNF）。 */
public final class NavalFcBankSol {
    public boolean owned;
    public boolean aimed;
    public boolean green;
    public boolean maxRange;
    public boolean auto;
    public double yaw;
    public double pitch;
    public int guns;
    public int lastFire;
    public String haveShell = "";
    public String wantShell = NavalFcMission.ANY_SHELL;
    public String status = "";
    public Vec3 muzzle = Vec3.ZERO;
    public Vec3 target = Vec3.ZERO;
    public Vec3 targetVel = Vec3.ZERO;
    public byte wpn;
    public float rangeM;
    public boolean laser;
    public float blastM;
    public int ready;
}

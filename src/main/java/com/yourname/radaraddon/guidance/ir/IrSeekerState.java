package com.yourname.radaraddon.guidance.ir;

import net.minecraft.world.phys.Vec3;

/** 导引头状态（弹体 NBT 持久化，见 IrSeekerStore）。 */
public final class IrSeekerState {
    /** 导引头光轴（世界方向，单位向量）；null = 尚未初始化。 */
    public Vec3 axis;
    public boolean locked;
    public int lostTicks;
    public String key="";
    /** 最近一次导引头输出：视线方向、质心距离、质心速度（格/秒）、结果。 */
    public Vec3 aimDir=Vec3.ZERO,aimVel=Vec3.ZERO;public double aimRange;public int outcome=IrSeekerStep.SEARCH;
    public long lastStep=Long.MIN_VALUE;
    /** World-space centroid at the last TRACK sample, including decoys; never grants MEMORY or a fuze target. */
    public Vec3 samplePoint;
    /** 引信：对主热源的最近距离。 */
    public double minDist=Double.MAX_VALUE;
    /** minDist 属于哪个热源；主热源一换就重置，免得把上一个目标的最近距离当成"掠过"。 */
    public String fuzeKey="";
    /** Where the missile was at minDist (a passing burst goes off there, not where the range started to open); null = none yet. */
    public Vec3 minAt;
    /**
     * IR-1 swept fuze: the ship the fuze measures against (kept through MEMORY), and where missile and ship centre were at the last
     * fuze sample, so the closest approach between two seeker steps (26-33 blocks apart at 2.5x speed) is not lost.
     */
    public long fuzeShip;
    public Vec3 fuzePrev,fuzeShipAt;
    /** IR-1: the target point at the last TRACK step and its game tick; MEMORY flies and slews the head to its extrapolation. */
    public Vec3 trackPoint;
    public long trackAt;
}

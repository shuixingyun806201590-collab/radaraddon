package com.yourname.radaraddon.guidance.ir;

import net.minecraft.world.phys.Vec3;
import java.util.UUID;

/** 导引头视场里的一个热源（顶层类：tick 路径禁止内部 record）。速度单位 格/秒。 */
public final class IrHeatSource {
    public static final int SHIP=0,LIVING=1,FLARE=2,CAMPAIGN=3,SUN=4;
    public final int kind;public final String key;public final Vec3 pos,vel;public double apparent;
    public long shipId,contact;public UUID entity;
    /** Resolved by aircraft racks when collecting visible candidates, before the display and selection cap. */
    public boolean friendlyToRack;
    /** 热焰弹：放弹的船号（0 = 未知）；不存档。 */
    public long launchShip;
    public IrHeatSource(int kind,String key,Vec3 pos,Vec3 vel,double apparent){this.kind=kind;this.key=key;this.pos=pos;this.vel=vel==null?Vec3.ZERO:vel;this.apparent=apparent;}
    public boolean decoy(){return kind==FLARE||kind==SUN;}
}

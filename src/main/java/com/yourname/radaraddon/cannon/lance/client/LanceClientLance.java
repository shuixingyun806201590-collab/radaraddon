package com.yourname.radaraddon.cannon.lance.client;

import com.yourname.radaraddon.cannon.lance.LancePhase;
import com.yourname.radaraddon.cannon.lance.LanceStage;
import net.minecraft.world.phys.Vec3;

/** 客户端一门光矛的显示态（来自 LanceBeamPacket，按服务端实体 id 作键）。顶层类。 */
final class LanceClientLance {
    final int id;
    LancePhase phase = LancePhase.IDLE;
    LanceStage stage = LanceStage.NONE;
    double heat;
    double charge;
    boolean hit;
    int radiators = 1;
    int guides;
    Vec3 from;
    Vec3 to;
    Vec3 prevFrom;
    Vec3 prevTo;
    /** 包里的世界远端（船上命中时保持它；船上空射时由 LanceShipBeam 用 freeLen 算）。 */
    Vec3 packetTo;
    java.util.UUID limbId;
    Vec3 limbExit, limbBack;
    /** 船上（TK-015）：shipId、炮口/炮轴船锚点、空射射程（shipId 0 = 不在船上）。 */
    long shipId;
    com.yourname.radaraddon.vs2.ShipAnchorPoint muzzleAnchor;
    com.yourname.radaraddon.vs2.ShipAnchorPoint boreAnchor;
    double freeLen;
    long updateTick;
    long overloadSince = -1;
    long stopTick = -1;
    long fireTick = -1;
    long chargeTick = -1;
    /** 显示用热量：包里 heat 每 10 tick 才更新一次，这里每 tick 追 1/4，散热片红热连续变化。 */
    double heatShown;
    long bindAt = Long.MIN_VALUE;
    /** 延时一次性声 {到点 tick, LanceSoundCue 序号}。 */
    final java.util.List<long[]> pending = new java.util.ArrayList<>();
    int smokeSerial;
    LanceLoopSound fireStart;
    LanceLoopSound fireLoop;
    LanceLoopSound impactLoop;

    LanceClientLance(int id) {
        this.id = id;
    }

    Vec3 lerpFrom(double t) {
        return prevFrom == null ? from : prevFrom.lerp(from, t);
    }

    Vec3 lerpTo(double t) {
        return prevTo == null ? to : prevTo.lerp(to, t);
    }

    /** 最近一次开火包里的炮轴（充能/冷却包 to = from，沿用上次方向）。 */
    Vec3 axis;

    Vec3 dir() {
        Vec3 d = to.subtract(from);
        double l = d.length();
        if (l >= 1.0e-4) axis = d.scale(1.0 / l);
        return axis;
    }

    void stopSounds() {
        if (fireStart != null) fireStart.finish();
        if (fireLoop != null) fireLoop.finish();
        if (impactLoop != null) impactLoop.finish();
        fireStart = null;
        fireLoop = null;
        impactLoop = null;
    }
}

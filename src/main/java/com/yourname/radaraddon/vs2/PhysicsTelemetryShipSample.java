package com.yourname.radaraddon.vs2;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;

/**
 * 单船遥测样本。顶层 record：禁止写成 {@code PhysicsTelemetry$ShipSample}
 *（Forge 包解码 / GUI 会 CNF，jar 里有 {@code $ShipSample} 也没用）。
 */
public record PhysicsTelemetryShipSample(
        long id,
        String name,
        Vec3 pos,
        Vec3 vel,
        double speed,
        double mass,
        double volume,
        double aabbMax,
        int stalledTicks,
        boolean nan,
        boolean huge,
        boolean closePair,
        boolean oversizedAabb,
        double suspectScore,
        PhysicsTelemetryRisk risk,
        String riskTag,
        String life,
        boolean frozen,
        int forceHits,
        int torqueHits,
        float forceMag,
        long javaNs,
        long closeWith,
        boolean inducerHot,
        boolean islandHot
) {
    public void write(FriendlyByteBuf buf) {
        buf.writeLong(id);
        buf.writeUtf(PhysicsTelemetry.clipUtf(name, 48), 48);
        buf.writeDouble(pos.x);
        buf.writeDouble(pos.y);
        buf.writeDouble(pos.z);
        buf.writeDouble(PhysicsTelemetry.finite(vel.x));
        buf.writeDouble(PhysicsTelemetry.finite(vel.y));
        buf.writeDouble(PhysicsTelemetry.finite(vel.z));
        buf.writeFloat(PhysicsTelemetry.finiteF(speed));
        buf.writeFloat(PhysicsTelemetry.finiteF(mass));
        buf.writeFloat(PhysicsTelemetry.finiteF(volume));
        buf.writeFloat(PhysicsTelemetry.finiteF(aabbMax));
        buf.writeVarInt(stalledTicks);
        buf.writeBoolean(nan);
        buf.writeBoolean(huge);
        buf.writeBoolean(closePair);
        buf.writeBoolean(oversizedAabb);
        buf.writeFloat(PhysicsTelemetry.finiteF(suspectScore));
        buf.writeEnum(risk);
        buf.writeUtf(PhysicsTelemetry.clipUtf(riskTag, 64), 64);
        buf.writeUtf(PhysicsTelemetry.clipUtf(life == null ? "PARKED" : life, 16), 16);
        buf.writeBoolean(frozen);
        buf.writeVarInt(forceHits);
        buf.writeVarInt(torqueHits);
        buf.writeFloat(PhysicsTelemetry.finiteF(forceMag));
        buf.writeLong(javaNs);
        buf.writeLong(closeWith);
        buf.writeBoolean(inducerHot);
        buf.writeBoolean(islandHot);
    }

    public static PhysicsTelemetryShipSample read(FriendlyByteBuf buf) {
        long id = buf.readLong();
        String name = buf.readUtf(48);
        Vec3 pos = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        Vec3 vel = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        double speed = buf.readFloat();
        double mass = buf.readFloat();
        double volume = buf.readFloat();
        double aabbMax = buf.readFloat();
        int stalled = buf.readVarInt();
        boolean nan = buf.readBoolean();
        boolean huge = buf.readBoolean();
        boolean close = buf.readBoolean();
        boolean over = buf.readBoolean();
        double score = buf.readFloat();
        PhysicsTelemetryRisk risk = buf.readEnum(PhysicsTelemetryRisk.class);
        String tag = buf.readUtf(64);
        String life = buf.readUtf(16);
        boolean frozen = buf.readBoolean();
        int forceHits = buf.readVarInt();
        int torqueHits = buf.readVarInt();
        float forceMag = buf.readFloat();
        long javaNs = buf.readLong();
        long closeWith = buf.readLong();
        boolean inducerHot = buf.readBoolean();
        boolean islandHot = buf.readBoolean();
        return new PhysicsTelemetryShipSample(id, name, pos, vel, speed, mass, volume, aabbMax,
                stalled, nan, huge, close, over, score, risk, tag, life, frozen,
                forceHits, torqueHits, forceMag, javaNs, closeWith, inducerHot, islandHot);
    }
}

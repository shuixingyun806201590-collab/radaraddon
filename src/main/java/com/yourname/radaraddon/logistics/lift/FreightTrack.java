package com.yourname.radaraddon.logistics.lift;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** Loaded server-side handle to the dispatcher's saved NBT. The view itself is never persisted. */
final class FreightTrack {
    final UUID job, owner;
    final FreightKind kind;
    final CompoundTag state;
    final FreightMotion motion = new FreightMotion();
    FreightBlueprint model;
    FreightEntity entity;
    long lastPose = Long.MIN_VALUE;
    int lastEntity = -1;
    boolean moving;

    /** FarUnits reserves the top byte for its own VTR prefix. Keep 0xD in bits 52-55 for freight. */
    static long sourceId(UUID job) {
        long hash = job.getMostSignificantBits() ^ Long.rotateLeft(job.getLeastSignificantBits(), 23);
        return 0x00d0000000000000L | (hash & 0x000fffffffffffffL);
    }

    FreightTrack(UUID job, UUID owner, FreightKind kind, CompoundTag state, Vec3 start, Vec3 target) {
        this.job = job;
        this.owner = owner;
        this.kind = kind;
        this.state = state;
        if (!state.contains("structureHp")) state.putFloat("structureHp", kind.health);
        if (!state.contains("deckY")) {
            motion.launch(start.x, start.y, start.z, target.x, target.z);
            return;
        }
        motion.x = state.getDouble("x");
        motion.y = state.getDouble("y");
        motion.z = state.getDouble("z");
        motion.vx = state.getDouble("vx");
        motion.vy = state.getDouble("vy");
        motion.vz = state.getDouble("vz");
        motion.yaw = state.getDouble("yaw");
        motion.pitch = state.getDouble("pitch");
        motion.roll = state.getDouble("bank");
        motion.pitchRate = state.getDouble("pitchRate");
        motion.deckY = state.getDouble("deckY");
        motion.spin = state.getDouble("spin");
        motion.airspeedLimit = state.getDouble("airspeedLimit");
        motion.departureYaw = state.getDouble("departureYaw");
        motion.circuit = state.getInt("circuit");
        motion.diversionDistance = state.getDouble("diversionDistance");
        motion.brakeForce = state.getDouble("brakeForce");
        motion.brakeSpeed = state.getDouble("brakeSpeed");
        motion.roadSpeed = state.getDouble("roadSpeed");
        motion.stage = state.getInt("stage");
        motion.age = state.getInt("age");
        motion.crashTicks = state.getInt("crashTicks");
    }

    void save() {
        state.putDouble("x", motion.x);
        state.putDouble("y", motion.y);
        state.putDouble("z", motion.z);
        state.putDouble("vx", motion.vx);
        state.putDouble("vy", motion.vy);
        state.putDouble("vz", motion.vz);
        state.putDouble("yaw", motion.yaw);
        state.putDouble("pitch", motion.pitch);
        state.putDouble("bank", motion.roll);
        state.putDouble("pitchRate", motion.pitchRate);
        state.putDouble("deckY", motion.deckY);
        state.putDouble("spin", motion.spin);
        if (kind == FreightKind.PLANE) {
            state.putDouble("airspeedLimit", motion.airspeedLimit);
            state.putDouble("departureYaw", motion.departureYaw);
            state.putInt("circuit", motion.circuit);
            state.putDouble("diversionDistance", motion.diversionDistance);
            state.putDouble("brakeForce", motion.brakeForce);
            state.putDouble("brakeSpeed", motion.brakeSpeed);
        } else if (kind == FreightKind.TRUCK) {
            state.putDouble("roadSpeed", motion.roadSpeed);
        }
        state.putInt("stage", motion.stage);
        state.putInt("age", motion.age);
        state.putInt("crashTicks", motion.crashTicks);
    }

    float hp() {
        return state.getFloat("structureHp");
    }

    boolean damage(float amount) {
        if (!(amount > 0) || !(hp() > 0) || !Float.isFinite(amount)) return false;
        state.putFloat("structureHp", Math.max(0, hp() - amount));
        return true;
    }

    void discard() {
        if (entity != null && !entity.isRemoved()) entity.discard();
        entity = null;
    }
}

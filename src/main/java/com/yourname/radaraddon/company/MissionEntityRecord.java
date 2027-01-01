package com.yourname.radaraddon.company;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

public final class MissionEntityRecord {
    public final UUID recordId;
    public final String role;
    public final Vec3 targetPos;
    public Vec3 pos;
    public UUID entityUuid;
    public long shipId;
    public float health = 1;
    public MissionEntityState state = MissionEntityState.PENDING;
    public CompoundTag memory = new CompoundTag();
    public boolean lost;
    // A partial deployment is rolled back from memory after a restart, never resumed on stale terrain.
    MissionWorkPlan work;
    MissionWorkJournal undo;

    public MissionEntityRecord(UUID id, String role, Vec3 pos) {
        this.recordId = id;
        this.role = role;
        this.pos = this.targetPos = pos;
        this.entityUuid = id;
    }

    public boolean mobile() {
        return role.startsWith("CAP_") || role.startsWith("INTERCEPT_") || role.startsWith("HVT_")
                || role.equals("CAS_SOLDIER") || role.equals("CAS_TANK");
    }

    public boolean dead() { return state == MissionEntityState.DESTROYED; }
    public boolean radar() { return role.endsWith("_RADAR"); }
    public BlockPos root() { return BlockPos.containing(pos); }

    public void observe(MissionEntityState next, float hp) {
        if (dead() || next == MissionEntityState.PENDING && state != next) return;
        state = next;
        if (next == MissionEntityState.SPAWNED) health = Math.max(.001f, hp);
        if (dead()) health = 0;
    }

    public void retry() {
        if (dead()) return;
        memory = new CompoundTag();
        shipId = 0;
        state = MissionEntityState.PENDING;
        entityUuid = recordId;
        pos = targetPos;
        health = 1;
        lost = false;
    }

    CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", recordId);
        t.putString("role", role);
        t.putDouble("ax", targetPos.x); t.putDouble("ay", targetPos.y); t.putDouble("az", targetPos.z);
        t.putDouble("x", pos.x); t.putDouble("y", pos.y); t.putDouble("z", pos.z);
        t.putUUID("entity", entityUuid);
        t.putLong("ship", shipId);
        t.putFloat("hp", health);
        t.putBoolean("lost", lost);
        t.putString("state", state.name());
        t.put("memory", memory.copy());
        return t;
    }

    static MissionEntityRecord load(CompoundTag t) {
        MissionEntityRecord r = new MissionEntityRecord(t.getUUID("id"), t.getString("role"),
                new Vec3(t.getDouble("ax"), t.getDouble("ay"), t.getDouble("az")));
        r.pos = new Vec3(t.getDouble("x"), t.getDouble("y"), t.getDouble("z"));
        if (t.hasUUID("entity")) r.entityUuid = t.getUUID("entity");
        r.shipId = t.getLong("ship");
        r.health = t.getFloat("hp");
        r.lost = t.getBoolean("lost");
        r.memory = t.getCompound("memory");
        try { r.state = MissionEntityState.valueOf(t.getString("state")); }
        catch (IllegalArgumentException ignored) { r.state = MissionEntityState.UNLOADED_ALIVE; }
        return r;
    }
}

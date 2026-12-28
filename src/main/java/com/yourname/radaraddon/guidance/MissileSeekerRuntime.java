package com.yourname.radaraddon.guidance;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 每枚弹的导引头运行时（阶段、分频、记忆）。 */
public final class MissileSeekerRuntime {

    public static final int BOOST_TICKS = 10;
    public static final double TERMINAL_RANGE = 80.0;
    public static final int MID_PERIOD = 3;
    /** 单维每 tick 高精度末制导上限 */
    public static final int MAX_TERMINAL_PER_TICK = 128;
    public static final int MEM_HOLD = 12;
    public static final int MEM_LOST = 24;
    public static final int MEM_IR = 25;
    public static final int MEM_SHIP_AA = 40;

    public SeekerPhase phase = SeekerPhase.BOOST;
    public int age;
    public int memoryTicks;
    public long lastSteerGameTime = -1;
    public float gimbalAzDeg;
    public float gimbalElDeg;
    public boolean inFov = true;
    /** 1=还能大机动。大角度转弯会把它耗掉，耗尽后转不回视场。 */
    public double maneuver = 1.0;
    public boolean energyBroke;
    public double losDot = 1.0;
    public boolean lastRfSeen = false;
    public long lastRfTick = -1;
    public byte lamps;
    public boolean gSaturated;
    public long lastTrackPushTick = -1;
    /** RF estimates belong to this receiver; another missile's seeker cannot refresh them. */
    public com.yourname.radaraddon.radar.RadarObservation lastPlatformObservation;
    public final com.yourname.radaraddon.radar.AirborneTrackFile seekerTracks =
            new com.yourname.radaraddon.radar.AirborneTrackFile();
    public long lastSeekerQueryTick = -1;
    public long seekerTarget;
    public boolean seekerActive;

    public static final String NBT_GIM_AZ = "radaraddon_gim_az";
    public static final String NBT_GIM_EL = "radaraddon_gim_el";

    private static final Map<UUID, MissileSeekerRuntime> BY_MISSILE = new ConcurrentHashMap<>();

    public static MissileSeekerRuntime get(UUID id) {
        return BY_MISSILE.computeIfAbsent(id, u -> new MissileSeekerRuntime());
    }

    public static void remove(UUID id) {
        BY_MISSILE.remove(id);
    }

    public static void clearAll() {
        BY_MISSILE.clear();
    }

    public boolean shouldSteerThisTick(long gameTime, double distAim, boolean forceTerminal) {
        age++;
        if (phase == SeekerPhase.LOST) return true;
        if (phase == SeekerPhase.LOST_MEMORY) return true;

        if (age <= BOOST_TICKS) {
            phase = SeekerPhase.BOOST;
            return true;
        }
        if (forceTerminal || distAim <= TERMINAL_RANGE) {
            phase = SeekerPhase.TERMINAL;
            return true;
        }
        phase = SeekerPhase.MIDCOURSE;
        if (lastSteerGameTime < 0 || gameTime - lastSteerGameTime >= MID_PERIOD) {
            lastSteerGameTime = gameTime;
            return true;
        }
        return false;
    }

    public void markLostMemory() {
        phase = SeekerPhase.LOST_MEMORY;
    }

    public void markLost() {
        phase = SeekerPhase.LOST;
    }

    public void loadGimbal(Entity missile) {
        if (missile == null) return;
        CompoundTag nbt = missile.getPersistentData();
        if (nbt.contains(NBT_GIM_AZ)) {
            gimbalAzDeg = nbt.getShort(NBT_GIM_AZ) * 0.1f;
        }
        if (nbt.contains(NBT_GIM_EL)) {
            gimbalElDeg = nbt.getShort(NBT_GIM_EL) * 0.1f;
        }
    }

    public void storeGimbal(Entity missile) {
        if (missile == null) return;
        CompoundTag nbt = missile.getPersistentData();
        nbt.putShort(NBT_GIM_AZ, (short) Math.round(gimbalAzDeg * 10.0f));
        nbt.putShort(NBT_GIM_EL, (short) Math.round(gimbalElDeg * 10.0f));
    }

    /** 出锥累加记忆；回锥清零。丢锁判定在 {@link SeekerBrain} 按弹种做。 */
    public void noteFov(boolean nowInFov) {
        noteFov(nowInFov, MEM_HOLD);
    }

    public void noteFov(boolean nowInFov, int holdTicks) {
        inFov = nowInFov;
        if (nowInFov) {
            memoryTicks = 0;
            if (phase == SeekerPhase.LOST_MEMORY || phase == SeekerPhase.LOST) {
                phase = SeekerPhase.TERMINAL;
            }
        } else {
            memoryTicks++;
            if (memoryTicks >= Math.max(1, holdTicks) && phase != SeekerPhase.LOST) {
                markLostMemory();
            }
        }
    }
}

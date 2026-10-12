package com.yourname.radaraddon.client;

import com.yourname.radaraddon.airborne.AirbornePgMission;
import com.yourname.radaraddon.network.AirborneMissionSyncPacket;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** 精确制导任务客户端缓存。 */
public final class AirborneMissionClient {

    public static BlockPos fcrPos;
    public static byte selectedId;
    @Nullable
    public static BlockPos bindRack;
    public static float ownAlt;
    public static float maxRange;
    public static final List<AirbornePgMission> missions = new ArrayList<>();
    public static long updatedAtMs;

    private AirborneMissionClient() {}

    public static void accept(AirborneMissionSyncPacket p) {
        fcrPos = p.fcrPos;
        selectedId = p.selectedId;
        bindRack = p.hasBind ? p.bindRack : null;
        ownAlt = p.ownAlt;
        maxRange = p.maxRange;
        missions.clear();
        if (p.missions != null) missions.addAll(p.missions);
        updatedAtMs = System.currentTimeMillis();
    }

    public static boolean fresh(@Nullable BlockPos fcr) {
        if (updatedAtMs == 0L || System.currentTimeMillis() - updatedAtMs > 8000L) return false;
        return fcr == null || fcr.equals(fcrPos);
    }

    @Nullable
    public static AirbornePgMission selected() {
        return get(selectedId);
    }

    @Nullable
    public static AirbornePgMission get(byte id) {
        for (AirbornePgMission m : missions) {
            if (m.id == id) return m;
        }
        return null;
    }

    @Nullable
    public static AirbornePgMission primaryLive() {
        AirbornePgMission sel = selected();
        if (sel != null && (sel.status == AirbornePgMission.ACTIVE || sel.status == AirbornePgMission.PAUSED)) {
            return sel;
        }
        for (AirbornePgMission m : missions) {
            if (m.status == AirbornePgMission.ACTIVE) return m;
        }
        return sel;
    }

    @Nullable
    public static BlockPos nextDropRack() {
        AirbornePgMission m = primaryLive();
        if (m == null || m.status == AirbornePgMission.DONE) return null;
        AirbornePgMission.Leg n = m.status == AirbornePgMission.ACTIVE ? m.nextInRing() : null;
        if (n == null) n = m.nextPlanned();
        return n != null ? n.rack : null;
    }

    public static boolean anyMarkers() {
        for (AirbornePgMission m : missions) {
            if (!m.legs.isEmpty()) return true;
        }
        return false;
    }
}

package com.yourname.radaraddon.client;

import com.yourname.radaraddon.network.CrewBusSyncPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** 同船机组快照（客户端）。 */
public final class CrewBusClient {
    public static BlockPos fcrPos;
    public static BlockPos radarPos;
    public static boolean paired;
    public static long pilotLock;
    public static long wsoCue;
    public static Vec3 wsoCuePos = Vec3.ZERO;
    public static boolean eoWso;
    public static boolean hasGps;
    public static Vec3 gps = Vec3.ZERO;
    public static float desiredAlt;
    public static float desiredHdg;
    public static float hdgErr;
    public static float altErr;
    public static float altNow;
    public static float pitchLo;
    public static float pitchHi;
    public static float tRel;
    public static boolean inBasket;
    public static String cueText = "";
    public static boolean radarLookValid;
    public static float radarLookYaw;
    public static float radarLookPitch;
    public static boolean fcrLookValid;
    public static float fcrLookYaw;
    public static float fcrLookPitch;
    public static short cueBoostRemain;
    public static long updatedAtMs;

    private CrewBusClient() {}

    public static void accept(CrewBusSyncPacket p) {
        fcrPos = p.fcrPos;
        radarPos = p.radarPos;
        paired = p.paired;
        pilotLock = p.pilotLock;
        wsoCue = p.wsoCue;
        wsoCuePos = p.wsoCuePos;
        eoWso = p.eoWso;
        hasGps = p.hasGps;
        gps = p.gps;
        desiredAlt = p.desiredAlt;
        desiredHdg = p.desiredHdg;
        hdgErr = p.hdgErr;
        altErr = p.altErr;
        altNow = p.altNow;
        pitchLo = p.pitchLo;
        pitchHi = p.pitchHi;
        tRel = p.tRel;
        inBasket = p.inBasket;
        cueText = p.cueText != null ? p.cueText : "";
        radarLookValid = p.radarLookValid;
        radarLookYaw = p.radarLookYaw;
        radarLookPitch = p.radarLookPitch;
        fcrLookValid = p.fcrLookValid;
        fcrLookYaw = p.fcrLookYaw;
        fcrLookPitch = p.fcrLookPitch;
        cueBoostRemain = p.cueBoostRemain;
        updatedAtMs = System.currentTimeMillis();
    }

    public static boolean cueBoosted() {
        return fresh() && cueBoostRemain > 0;
    }

    public static boolean fresh() {
        return updatedAtMs != 0L && System.currentTimeMillis() - updatedAtMs < 4000L;
    }
}

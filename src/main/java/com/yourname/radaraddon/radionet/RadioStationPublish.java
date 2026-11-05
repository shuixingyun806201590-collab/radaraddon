package com.yourname.radaraddon.radionet;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.block.entity.AirborneFcrBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.radar.ScanContext;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 战术电台 / 机载 FCR 共用 RadioNet 索引。顶层类，禁止塞进 BE。
 */
public final class RadioStationPublish {

    private RadioStationPublish() {}

    public static void put(ServerLevel sl, BlockPos pos, int iff, String callsign) {
        if (sl == null || pos == null || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
        RadioStationSnap s = new RadioStationSnap();
        s.pos = pos.immutable();
        s.iff = IffRegistry.clamp(iff);
        s.callsign = callsign == null ? "" : callsign;
        Vec3 w = VsShipCache.getBlockWorldPos(sl, pos);
        s.wx = w.x;
        s.wy = w.y;
        s.wz = w.z;
        if (VS2ReflectionHelper.isVS2Present()) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(sl, pos);
            if (ship != null) {
                s.shipId = VS2ReflectionHelper.getShipId(ship);
                s.shipSlug = VS2ReflectionHelper.getShipSlug(ship);
            }
        }
        RadioNetIndex.put(sl, s);
    }

    /**
     * 索引只是提示：这个坐标此刻真有一台属于 {@code iff} 网的站点（战术电台或机载火控）。
     * 只读已存在的方块实体，不加载区块。PL-014 D8（用户 11-05）：AI 通信链与玩家网同口径，认机载火控。
     */
    public static boolean isLiveStation(ServerLevel sl, @Nullable BlockPos pos, int iff) {
        if (sl == null || pos == null || iff <= 0) return false;
        net.minecraft.world.level.block.entity.BlockEntity be = com.yourname.radaraddon.world.ExistingBlockEntities.get(sl, pos);
        if (be instanceof TacticalRadioBlockEntity radio) return !radio.isRemoved() && radio.getIffCode() == iff;
        if (be instanceof AirborneFcrBlockEntity fcr) return !fcr.isRemoved() && iffOfFcr(sl, fcr) == iff;
        return false;
    }

    public static void fromFcr(ServerLevel sl, @Nullable AirborneFcrBlockEntity fcr) {
        if (sl == null || fcr == null || fcr.isRemoved()) return;
        put(sl, fcr.getBlockPos(), iffOfFcr(sl, fcr), fcr.getRadioCallsign());
    }

    public static int iffOfFcr(ServerLevel sl, AirborneFcrBlockEntity fcr) {
        if (sl == null || fcr == null) return 0;
        AirborneRadarBlockEntity radar = fcr.pairedRadar(sl);
        if (radar != null) return IffRegistry.clamp(radar.getIffCode());
        if (fcr.getRadioIff() > 0) return IffRegistry.clamp(fcr.getRadioIff());
        long sid = ScanContext.ownShipId(sl, fcr.getBlockPos());
        if (sid != 0L) return IffRegistry.get(sl, sid);
        return 0;
    }

    public static void bindFcrIff(ServerLevel sl, AirborneFcrBlockEntity fcr, int code) {
        bindFcrIff(sl, fcr, code, null);
    }

    public static void bindFcrIff(ServerLevel sl, AirborneFcrBlockEntity fcr, int code,
                                  @Nullable ServerPlayer player) {
        if (sl == null || fcr == null) return;
        int c = IffRegistry.clamp(code);
        fcr.setRadioIff(c);
        long shipId = ScanContext.ownShipId(sl, fcr.getBlockPos());
        AirborneRadarBlockEntity radar = fcr.pairedRadar(sl);
        if (radar != null) {
            radar.setIffCode(c, shipId, player);
        } else if (shipId != 0L) {
            IffRegistry.setByPlayer(sl, shipId, c, "radiostation@ship=" + shipId, player);
        }
        fromFcr(sl, fcr);
    }
}

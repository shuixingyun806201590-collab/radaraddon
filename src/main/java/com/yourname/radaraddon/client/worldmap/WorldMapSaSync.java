package com.yourname.radaraddon.client.worldmap;

import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.combat.IncomingMunitionFilter;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.WorldMapSaPacket;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import com.yourname.radaraddon.network.WorldMapSaMun;

/**
 * 给打开 GPS 图的玩家同步友军舰与本舰弹药。
 */
public final class WorldMapSaSync {

    private static final double RANGE = 12000.0;
    private static final int INTERVAL = 5;
    private static final int MAX_FRIENDS = 40;
    private static final int MAX_MUNS = 24;

    private WorldMapSaSync() {}

    public static void tick(MinecraftServer server) {
        if (server == null || server.getTickCount() % INTERVAL != 0) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!(p.level() instanceof ServerLevel sl)) continue;
            send(sl, p);
        }
    }

    private static void send(ServerLevel sl, ServerPlayer player) {
        Object own = VS2ReflectionHelper.getShipManagingPos(sl, player.blockPosition());
        long ownId = own == null ? 0L : VS2ReflectionHelper.getShipId(own);
        Vec3 origin = player.position();

        long[] friends = friendsNear(sl, ownId, origin);
        List<WorldMapSaMun> muns = ownId == 0L
                ? List.of()
                : munsNear(sl, ownId, origin);

        if (friends.length == 0 && muns.isEmpty() && ownId == 0L) return;
        RadarAddonNetwork.sendToClient(player, new WorldMapSaPacket(friends, muns));
    }

    private static long[] friendsNear(ServerLevel sl, long ownId, Vec3 origin) {
        if (ownId == 0L) return new long[0];
        List<Long> ids = new ArrayList<>();
        for (var ship : VsShipCache.queryAround(sl, origin, RANGE, Double.NEGATIVE_INFINITY)) {
            if (ship.id() == ownId || ship.id() <= 0) continue;
            if (!IffRegistry.isFriend(sl, ownId, ship.id())) continue;
            ids.add(ship.id());
            if (ids.size() >= MAX_FRIENDS) break;
        }
        long[] out = new long[ids.size()];
        for (int i = 0; i < ids.size(); i++) out[i] = ids.get(i);
        return out;
    }

    private static List<WorldMapSaMun> munsNear(ServerLevel sl, long ownId, Vec3 origin) {
        List<WorldMapSaMun> out = new ArrayList<>();
        for (var entry : ActiveMissileIndex.query(sl, origin, RANGE)) {
            if (out.size() >= MAX_MUNS) break;
            Entity e = com.yourname.radaraddon.ActiveMissileIndex.resolve(sl, entry.id());
            if (e == null || !e.isAlive() || e.isRemoved()) continue;
            long launch = IncomingMunitionFilter.resolveLaunchShip(sl, e);
            if (launch == 0L) launch = BreadMissileVsSafety.launchShipId(e);
            if (launch != ownId) continue;
            Vec3 p = e.position();
            Vec3 v = e.getDeltaMovement();
            out.add(new WorldMapSaMun(e.getUUID(),
                    (float) p.x, (float) p.y, (float) p.z,
                    (float) v.x, (float) v.z, classify(e)));
        }
        return out;
    }

    private static byte classify(Entity e) {
        if (IncomingMunitionFilter.isInterceptor(e)) return WorldMapSaPacket.TYPE_APS;
        ResourceLocation key = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
        String s = ((key != null ? key.toString() : "") + " " + e.getClass().getName()).toLowerCase();
        if (s.contains("nuke") || s.contains("nuclear")) return WorldMapSaPacket.TYPE_TBM;
        if (s.contains("cruise")) return WorldMapSaPacket.TYPE_CM;
        if (s.contains("jdam") || s.contains("bomb")) return WorldMapSaPacket.TYPE_PGM;
        if (s.contains("torpedo")) return WorldMapSaPacket.TYPE_TORP;
        if (s.contains("close") || s.contains("far") || s.contains("aam") || s.contains("antiair")) {
            return WorldMapSaPacket.TYPE_AAM;
        }
        return WorldMapSaPacket.TYPE_MSL;
    }
}

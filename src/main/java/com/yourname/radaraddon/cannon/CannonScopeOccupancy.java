package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.firecontrol.MunitionProbe;
import com.yourname.radaraddon.network.CannonScopeLoadoutPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import com.yourname.radaraddon.firecontrol.MunitionLoadout;

/** 贴装炮镜单用户占用（按维度+炮架坐标）。 */
public final class CannonScopeOccupancy {

    private static final Map<String, Map<Long, UUID>> OCCUPIED = new ConcurrentHashMap<>();
    private static int syncTick;

    private CannonScopeOccupancy() {}

    public static boolean tryOccupy(ServerLevel level, BlockPos mount, UUID user) {
        String dim = CannonScopeAttachments.dimKey(level);
        Map<Long, UUID> map = OCCUPIED.computeIfAbsent(dim, k -> new ConcurrentHashMap<>());
        long key = mount.asLong();
        UUID cur = map.get(key);
        if (cur != null && !cur.equals(user) && level.getPlayerByUUID(cur) instanceof ServerPlayer owner && owner.isAlive() && !owner.hasDisconnected()) {
            return false;
        }
        map.put(key, user);
        return true;
    }

    public static void release(ServerLevel level, BlockPos mount, @Nullable UUID user) {
        Map<Long, UUID> map = OCCUPIED.get(CannonScopeAttachments.dimKey(level));
        if (map == null) return;
        long key = mount.asLong();
        UUID cur = map.get(key);
        if (cur == null) return;
        if (user == null || user.equals(cur)) {
            map.remove(key);
            ScopeAloneGuard.release(cur, mount);                    // SCOPE-M1 review 8.6 C1 / L4: that gun's anchor goes too
        }
    }

    public static void releasePlayer(UUID user) {
        if (user == null) return;
        ScopeAloneGuard.forget(user);                                  // SCOPE-M1: the lone entry's anchor and rates go too
        for (Map<Long, UUID> map : OCCUPIED.values()) {
            map.entrySet().removeIf(e -> user.equals(e.getValue()));
        }
        try {
            Class.forName("com.yourname.radaraddon.cannon.CannonScopeGps")
                    .getMethod("clear", UUID.class)
                    .invoke(null, user);
        } catch (Throwable ignored) {
        }
    }

    public static boolean isHeldBy(UUID user) {
        if (user == null) return false;
        for (Map<Long, UUID> map : OCCUPIED.values()) {
            if (map.containsValue(user)) return true;
        }
        return false;
    }

    public static boolean isOccupiedBy(ServerLevel level, BlockPos mount, UUID user) {
        if (level == null || mount == null || user == null) return false;
        Map<Long, UUID> map = OCCUPIED.get(CannonScopeAttachments.dimKey(level));
        if (map == null) return false;
        return user.equals(map.get(mount.asLong()));
    }

    /** CREW-P3 (code review r1 M5): who has this mount's scope (an online player in this level), null if nobody. Read-only. */
    @Nullable
    public static UUID occupant(ServerLevel level, BlockPos mount) {
        if (level == null || mount == null) return null;
        Map<Long, UUID> map = OCCUPIED.get(CannonScopeAttachments.dimKey(level));
        UUID u = map == null ? null : map.get(mount.asLong());
        return u != null && level.getPlayerByUUID(u) instanceof ServerPlayer p && p.isAlive() && !p.hasDisconnected() ? u : null;
    }

    @Nullable
    public static BlockPos mountHeldBy(ServerLevel level, UUID user) {
        if (level == null || user == null) return null;
        Map<Long, UUID> map = OCCUPIED.get(CannonScopeAttachments.dimKey(level));
        if (map == null || map.isEmpty()) return null;
        for (var e : map.entrySet()) {
            if (user.equals(e.getValue())) return BlockPos.of(e.getKey());
        }
        return null;
    }

    public static void busy(ServerPlayer player,BlockPos pos){
        var level=player.serverLevel();
        UUID owner=occupant(level,pos);
        var who=owner==null?null:level.getPlayerByUUID(owner);
        player.displayClientMessage(net.minecraft.network.chat.Component.literal("该炮塔当前正由 "+
            (who==null?"其他玩家":who.getName().getString())+" 操作中"),true);
    }

    public static void sendLoadout(ServerPlayer player, ServerLevel level, BlockPos mount) {
        if (player == null || level == null || mount == null) return;
        var nativeGun = TankCannonScope.gun(level, mount);
        if (nativeGun != null) {
            var kind = nativeGun.round();
            if (kind == null) kind = nativeGun.getReloadSnapshot().selected();
            boolean guided = kind == com.yourname.radaraddon.tank.TankAmmoKind.ATGM;
            RadarAddonNetwork.sendToClient(player, new CannonScopeLoadoutPacket(mount.immutable(), kind.speed(),
                    guided ? 0 : .025, guided ? 0 : .0005, false, kind.name()));
            return;
        }
        try {
            MunitionLoadout load = MunitionProbe.probeMount(level, mount);
            if (load == null) return;
            RadarAddonNetwork.sendToClient(player, new CannonScopeLoadoutPacket(
                    mount.immutable(), load.charge(), load.gravity(), load.cd(),
                    load.quadraticDrag(), load.label()));
        } catch (Throwable ignored) {
        }
    }

    /** 每 10 tick 向占用中的炮镜用户同步膛内装药。 */
    public static void tickSync(ServerLevel level) {
        if (level == null) return;
        syncTick++;
        if (syncTick % 10 != 0) return;
        String dim = CannonScopeAttachments.dimKey(level);
        Map<Long, UUID> map = OCCUPIED.get(dim);
        if (map == null || map.isEmpty()) return;
        for (var e : map.entrySet()) {
            ServerPlayer sp = level.getServer().getPlayerList().getPlayer(e.getValue());
            if (sp == null || sp.level() != level) continue;
            BlockPos mount = BlockPos.of(e.getKey());
            sendLoadout(sp, level, mount);
        }
    }
}

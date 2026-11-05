package com.yourname.radaraddon.radionet;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.ai.tac.GaDriver;
import com.yourname.radaraddon.ai.tac.GaRoster;
import com.yourname.radaraddon.ai.tac.GaSupport;
import com.yourname.radaraddon.arena.TaovAiBridge;
import com.yourname.radaraddon.compat.taov.TaovFactionBridge;
import com.yourname.radaraddon.network.NetworkGuards;
import com.yourname.radaraddon.shipyard.ChequeCurrency;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 召唤友方 AI 队友机（PL-014 R6，用户 11-05 E1–E8）：真 VS 实体 + jar 内 TAOV 蓝图，交给对地攻击 AI（{@link GaDriver#support}）飞，
 * 绕召唤点盘旋；本网新鲜敌对标记 600 m 内的敌方 AI 自己打；同网电台站点在地图上选标记"呼叫打击"→进场一轮再回盘旋。
 * 付费照米露：先扣券后生成，生成失败当场退；召唤者下线按剩余时间比例退；重启由 {@link AirSupportLedger} 处理。
 * 服务器线程。顶层类。
 */
public final class AirSupportOps {

    /** E1：可召唤的蓝图（AI_INFO 名）；不开放 jh17-nuke。 */
    public static final List<String> BLUEPRINTS = AirSupportCatalog.BLUEPRINTS;
    /** E2。 */
    public static final int COST = AirSupportCatalog.COST, PER_PLAYER = 1, PER_NET = 2;
    public static final long LOITER_TICKS = 8L * 60L * 20L;
    /** E8：召唤点地面以上。 */
    public static final double SPAWN_UP = 300, MAX_RANGE = 2100;
    /** TAOV 给了船号但船迟迟不出现 / 接管不上的时限。 */
    public static final long ACK_TICKS = 200L;
    public static final long MAINT_EVERY = 20L;

    private static final Map<Long, AirSupportSortie> SORTIES = new LinkedHashMap<>();
    private static long nextLocal = 1;

    private AirSupportOps() {}

    public static List<AirSupportSortie> all() {
        return new ArrayList<>(SORTIES.values());
    }

    @Nullable
    public static AirSupportSortie ownedBy(UUID owner) {
        for (AirSupportSortie s : SORTIES.values()) if (s.owner.equals(owner) && s.state != AirSupportSortie.GONE) return s;
        return null;
    }

    public static int activeOnNet(net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim, int iff) {
        int n = 0;
        for (AirSupportSortie s : SORTIES.values()) if (s.iff == iff && s.dim.equals(dim) && s.state != AirSupportSortie.GONE) n++;
        return n;
    }

    // ------------------------------------------------------------------ entry points

    /** 电台入口：玩家在本网电台/机载火控 10 格内，在 {@code point} 召唤第 {@code blueprint} 种队友机（付费）。 */
    public static String summon(ServerPlayer player, BlockPos radio, int blueprint, Vec3 point) {
        if (player == null) return "§c召唤失败";
        if (radio == null || BlockPos.ZERO.equals(radio)) {
            RadioStationSnap near = RadioNetOps.findNear(player);
            radio = near == null ? BlockPos.ZERO : near.pos;
        }
        if (!RadioNetOps.nearRadio(player, radio)) return "§c附近 10 格需要电台或机载火控";
        RadioStationSnap self = RadioNetIndex.get(player.serverLevel(), radio);
        if (self == null || self.iff <= 0) return "§c先打开电台/火控设置 IFF";
        return summonAs(player, self.iff, blueprint, point, true);
    }

    /** 核心：{@code pay=false} 只给 OP 验证命令用。 */
    public static String summonAs(ServerPlayer player, int iff, int blueprint, Vec3 point, boolean pay) {
        if (player == null || !(player.level() instanceof ServerLevel l) || !VS2ReflectionHelper.isLiveMinecraftLevel(l)) return "§c召唤失败";
        if (iff <= 0) return "§c先设置 IFF";
        if (blueprint < 0 || blueprint >= BLUEPRINTS.size()) return "§c没有这种队友机";
        if (point == null || !NetworkGuards.isFiniteVec(point)) return "§c召唤点无效";
        if (player.position().distanceToSqr(point.x, player.position().y, point.z) > MAX_RANGE * MAX_RANGE) return "§c召唤点太远（2100 格内）";
        if (ownedBy(player.getUUID()) != null) return "§e你已有一架队友机（每人同时 " + PER_PLAYER + " 架）";
        if (activeOnNet(l.dimension(), iff) >= PER_NET) return "§e本网已有 " + PER_NET + " 架队友机";
        String name = BLUEPRINTS.get(blueprint);
        String key = "default:" + name;
        if (!AirSupportSpawn.available(key)) return "§c服务器没有蓝图 " + key;
        if (!AirSupportSpawn.chunksReady(l, point)) return "§c召唤点区块没加载，靠近一点再召唤";
        double ground = GaDriver.groundAt(l, point.x, point.z);
        Vec3 at = new Vec3(point.x, Math.max(ground, l.getSeaLevel()) + SPAWN_UP, point.z);
        if (!AirSupportSpawn.clear(l, at)) return "§c召唤点上空不空，换个地方";
        int cost = pay ? COST : 0;
        if (pay) {
            if (!ChequeCurrency.itemsPresent()) return "§c未安装绿宝石券（taov_core:emerald_cheque）";
            int have = ChequeCurrency.balanceInInventory(player.getInventory());
            if (have < cost) return "§c券不够（队友机 " + cost + "，现有 " + have + "）";
            if (!ChequeCurrency.tryTake(player, cost)) return "§c扣券失败";
        }
        AirSupportLedger ledger = ledger(l.getServer());
        long id = ledger == null ? nextLocal++ : ledger.take(player.getUUID(), cost);
        String team = TaovFactionBridge.teamKey(player);
        if (team == null || team.isBlank()) team = player.getUUID().toString();
        long[] out = new long[1];
        String err = AirSupportSpawn.spawn(l, key, at, team, out);
        if (err != null) {
            if (ledger != null) ledger.settle(id);
            if (cost > 0) ChequeCurrency.giveChequePoints(player, cost);
            return "§c队友机没能起飞：" + err + (cost > 0 ? "，已退 " + cost + " 券" : "");
        }
        long now = l.getGameTime();
        AirSupportSortie s = new AirSupportSortie(id, player.getUUID(), player.getGameProfile().getName(), l.dimension(), iff, name, key, team,
                point, cost, now, now + LOITER_TICKS);
        s.shipId = out[0];
        SORTIES.put(id, s);
        GaDriver.reserveSupport(s.shipId);
        AirSupportHulls.add(s.shipId);
        IffRegistry.setTransient(l, s.shipId, iff);
        return "§a队友机 " + s.label() + " 起飞，在 (" + Math.round(point.x) + ", " + Math.round(point.z) + ") 上空盘旋 8 分钟"
                + (cost > 0 ? "，已扣 " + cost + " 券" : "");
    }

    /** 电台入口：同网站点在地图上选一个标记，呼叫盘旋中的队友机打一轮。 */
    public static String strike(ServerPlayer player, BlockPos radio, int markCode) {
        if (player == null) return "§c呼叫失败";
        if (radio == null || BlockPos.ZERO.equals(radio)) {
            RadioStationSnap near = RadioNetOps.findNear(player);
            radio = near == null ? BlockPos.ZERO : near.pos;
        }
        if (!RadioNetOps.nearRadio(player, radio)) return "§c附近 10 格需要电台或机载火控";
        ServerLevel l = player.serverLevel();
        RadioStationSnap self = RadioNetIndex.get(l, radio);
        if (self == null || self.iff <= 0) return "§c先打开电台/火控设置 IFF";
        RadioMarkSnap mark = null;
        for (RadioMarkSnap m : RadioNetSavedData.get(l).marks) {
            if (m.iff == self.iff && m.code == markCode) {
                mark = m;
                break;
            }
        }
        if (mark == null) return "§c没有这个标记";
        return strikeAt(player, self.iff, new Vec3(mark.x, mark.y, mark.z));
    }

    /** 核心：挑本网一架能接的队友机（优先呼叫者自己的，否则离打击点最近的）下一轮打 {@code point}。 */
    public static String strikeAt(ServerPlayer player, int iff, Vec3 point) {
        if (player == null || !(player.level() instanceof ServerLevel l)) return "§c呼叫失败";
        if (point == null || !NetworkGuards.isFiniteVec(point)) return "§c打击点无效";
        AirSupportSortie pick = null;
        double best = Double.MAX_VALUE;
        String why = "§e本网没有盘旋中的队友机";
        for (AirSupportSortie s : SORTIES.values()) {
            if (s.iff != iff || s.state != AirSupportSortie.LOITER || !s.dim.equals(l.dimension())) continue;
            GaSupport g = GaDriver.supportOf(s.shipId);
            if (g == null) continue;
            if (!g.canStrike()) {
                why = g.striking() ? "§e队友机正在执行上一次呼叫" : "§e队友机的呼叫打击次数已用完";
                continue;
            }
            double d = s.owner.equals(player.getUUID()) ? -1 : s.anchor.distanceToSqr(point);
            if (d < best) {
                best = d;
                pick = s;
            }
        }
        if (pick == null) return why;
        String no = GaDriver.supportStrike(l, pick.shipId, point);
        if (no != null) return "§c" + no;
        pick.lastCaller = player.getUUID();
        return "§a" + pick.label() + " 收到，下一轮进场打 (" + Math.round(point.x) + ", " + Math.round(point.z) + ")";
    }

    /** 召唤者主动解散（不退券；E6 只对下线/重启退）。 */
    public static String dismiss(ServerPlayer player) {
        AirSupportSortie s = player == null ? null : ownedBy(player.getUUID());
        if (s == null) return "§e你没有队友机";
        end(player.getServer(), s, "召唤者解散", 0);
        return "§a" + s.label() + " 已解散返航";
    }

    // ------------------------------------------------------------------ lifecycle

    /** 每 {@link #MAINT_EVERY} tick：接管、刷新交战区与排除表、保持身份、回报、到期/用完/坠毁结算。 */
    public static void tick(MinecraftServer server) {
        if (server == null || SORTIES.isEmpty()) return;
        Set<Long> hulls = new HashSet<>();
        for (AirSupportSortie s : SORTIES.values()) if (s.shipId > 0) hulls.add(s.shipId);
        boolean pvp = RadioServerConfig.supportPvp();
        for (AirSupportSortie s : new ArrayList<>(SORTIES.values())) {
            ServerLevel l = server.getLevel(s.dim);
            if (l == null || !VS2ReflectionHelper.isLiveMinecraftLevel(l)) {
                end(server, s, "维度不在", s.used ? 0 : s.cost);
                continue;
            }
            long now = l.getGameTime();
            Object ship = VsPhysics.shipById(l, s.shipId);
            if (s.state == AirSupportSortie.SPAWNING) {
                String no = ship == null ? "等待 TAOV 生成" : GaDriver.support(l, s.shipId, GaRoster.loadout(s.blueprint), s.anchor);
                if (no == null) {
                    s.state = AirSupportSortie.LOITER;
                    tell(server, s.owner, "§a队友机 " + s.label() + " 就位，开始盘旋");
                } else if (now - s.startTick > ACK_TICKS) {
                    end(server, s, "没能接管：" + no, s.cost);
                }
                continue;
            }
            GaSupport g = GaDriver.supportOf(s.shipId);
            if (ship == null || g == null) {
                end(server, s, "队友机被击落或被收回", 0);
                continue;
            }
            g.pvp = pvp;
            g.exclude = hulls;
            g.zones = zones(l, s.iff);
            IffRegistry.setTransient(l, s.shipId, s.iff);
            AirSupportSpawn.keepInfo(ship, s.key, s.team);
            String report = g.takeReport();
            if (report != null) {
                tell(server, s.owner, "§b" + s.label() + "：" + report);
                if (s.lastCaller != null && !s.lastCaller.equals(s.owner)) tell(server, s.lastCaller, "§b" + s.label() + "：" + report);
            }
            if (!s.used && g.callPasses() + g.autoPasses() > 0) {
                s.used = true;
                AirSupportLedger ledger = ledger(server);
                if (ledger != null) ledger.markUsed(s.id);
            }
            if (now >= s.untilTick) end(server, s, "盘旋时间到", 0);
            else if (g.spent()) end(server, s, "弹药与轮次用完", 0);
        }
    }

    /** E6（11-05 修订）：召唤者下线 → 队友机消失，按剩余时间与剩余轮次两者比例取小退券。 */
    public static void logout(ServerPlayer player) {
        AirSupportSortie s = player == null ? null : ownedBy(player.getUUID());
        if (s == null) return;
        ServerLevel l = player.getServer() == null ? null : player.getServer().getLevel(s.dim);
        long now = l == null ? s.startTick : l.getGameTime();
        GaSupport g = GaDriver.supportOf(s.shipId);
        int total = GaSupport.CALL_PASSES + GaSupport.AUTO_PASSES;
        int left = g == null ? total : (GaSupport.CALL_PASSES - g.callPasses()) + (GaSupport.AUTO_PASSES - g.autoPasses());
        int refund = s.state == AirSupportSortie.SPAWNING ? s.cost : s.logoutRefund(now, left, total);
        end(player.getServer(), s, "召唤者下线", refund, player);
    }

    /** E6：开服时上一次运行未结的账——没打完一轮的全额转待退。 */
    public static void started(MinecraftServer server) {
        SORTIES.clear();
        AirSupportHulls.clear();
        AirSupportLedger ledger = ledger(server);
        if (ledger != null) ledger.restartSweep();
    }

    /** 登录时发还待退的券。 */
    public static void login(ServerPlayer player) {
        if (player == null) return;
        AirSupportLedger ledger = ledger(player.getServer());
        int c = ledger == null ? 0 : ledger.claim(player.getUUID());
        if (c > 0) {
            ChequeCurrency.giveChequePoints(player, c);
            player.displayClientMessage(Component.literal("§a上次服务器重启时队友机未完成任务，退回 " + c + " 券"), false);
        }
    }

    public static void stopped() {
        SORTIES.clear();
        AirSupportHulls.clear();
    }

    static void end(MinecraftServer server, AirSupportSortie s, String why, int refund) {
        end(server, s, why, refund, null);
    }

    /** 结算一架：放手、删船、清 IFF；账只结一次，退款只发一次。 */
    static void end(MinecraftServer server, AirSupportSortie s, String why, int refund, @Nullable ServerPlayer online) {
        if (s == null || s.state == AirSupportSortie.GONE) return;
        s.state = AirSupportSortie.GONE;
        SORTIES.remove(s.id);
        ServerLevel l = server == null ? null : server.getLevel(s.dim);
        AirSupportHulls.remove(s.shipId);
        if (l != null && s.shipId > 0) {
            GaDriver.endSupport(l, s.shipId, why);
            TaovAiBridge.purge(l, s.shipId);
            IffRegistry.setTransient(l, s.shipId, 0);
        }
        AirSupportLedger ledger = ledger(server);
        boolean first = ledger == null || ledger.settle(s.id);
        ServerPlayer owner = online != null ? online : server == null ? null : server.getPlayerList().getPlayer(s.owner);
        if (first && refund > 0 && owner != null) ChequeCurrency.giveChequePoints(owner, Math.min(refund, s.cost));
        if (owner != null) owner.displayClientMessage(Component.literal("§e队友机 " + s.label() + " 返航：" + why
                + (first && refund > 0 ? "，退回 " + Math.min(refund, s.cost) + " 券" : "")), false);
    }

    /** 本网新鲜（未过期）敌对标记的位置。 */
    static List<Vec3> zones(ServerLevel l, int iff) {
        List<Vec3> out = new ArrayList<>();
        for (RadioMarkSnap m : RadioNetSavedData.get(l).marks) {
            if (m.iff == iff && m.affiliation == RadioMarkSnap.AFF_HOSTILE) out.add(new Vec3(m.x, m.y, m.z));
        }
        return out;
    }

    private static void tell(MinecraftServer server, UUID who, String msg) {
        ServerPlayer p = server == null || who == null ? null : server.getPlayerList().getPlayer(who);
        if (p != null) p.displayClientMessage(Component.literal(msg), false);
    }

    @Nullable
    private static AirSupportLedger ledger(@Nullable MinecraftServer server) {
        ServerLevel ow = server == null ? null : server.overworld();
        return ow == null ? null : AirSupportLedger.get(ow);
    }

    public static String status(UUID viewer) {
        StringBuilder b = new StringBuilder();
        for (AirSupportSortie s : SORTIES.values()) {
            GaSupport g = GaDriver.supportOf(s.shipId);
            b.append(s.label()).append(" 船").append(s.shipId).append(" 网").append(String.format(Locale.ROOT, "%04d", s.iff))
                    .append(" 主").append(s.ownerName).append(s.state == AirSupportSortie.SPAWNING ? " 生成中" : " 盘旋")
                    .append(g == null ? "" : " 呼叫" + g.callPasses() + "/" + GaSupport.CALL_PASSES + " 自主" + g.autoPasses() + "/" + GaSupport.AUTO_PASSES
                            + (g.striking() ? " 执行呼叫中" : ""))
                    .append('\n');
        }
        return b.length() == 0 ? "没有队友机" : b.toString().trim();
    }
}

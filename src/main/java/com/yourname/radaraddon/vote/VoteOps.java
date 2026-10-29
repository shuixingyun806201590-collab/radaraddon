package com.yourname.radaraddon.vote;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 玩家投票 / TPA / 船只传送（自 KubeJS VT.js 移植并修 bug）。
 */
public final class VoteOps {

    public static final double NEED_PERCENT = 0.75;
    public static final int VOTE_SECONDS = 60;
    public static final int TPA_TIMEOUT_TICKS = 1800 * 20; // 30 min
    public static final long SHIPTP_COOLDOWN_MS = 2L * 60L * 1000L; // 2 min (user 10-29; was 1 h)
    public static final int EXECUTE_DELAY_TICKS = 60; // 3 s

    private static VoteSession session;
    private static int pendingExecuteAt = -1;
    private static String pendingExecuteType;

    /** key = target player UUID */
    private static final Map<UUID, TpaRequest> tpaRequests = new HashMap<>();
    /** key = player UUID → last successful shiptp epoch ms */
    private static final Map<UUID, Long> shiptpCooldowns = new HashMap<>();

    private VoteOps() {}

    public static void serverTick(MinecraftServer server) {
        int tick = server.getTickCount();

        if (pendingExecuteAt >= 0 && tick >= pendingExecuteAt) {
            String type = pendingExecuteType;
            pendingExecuteAt = -1;
            pendingExecuteType = null;
            if (type != null) executeAction(type, server);
        }

        if (session != null) {
            pruneOfflineAgreed(server);
            int online = server.getPlayerList().getPlayerCount();
            int need = needVotes(online);
            int agreed = countOnlineAgreed(server);
            if (agreed >= need && online >= 2) {
                passVote(server);
            } else if (tick >= session.deadlineTick) {
                clearSession();
                broadcast(server, "§c[投票] 投票超时。");
            } else {
                int left = (session.deadlineTick - tick + 19) / 20;
                if (left > 0 && left % 15 == 0 && left != session.lastAnnouncedLeft) {
                    session.lastAnnouncedLeft = left;
                    broadcast(server, "§e[投票] 剩余 §c" + left + " §f秒，当前 §a"
                            + agreed + "§f/" + need + " 票");
                }
            }
        }

        if (!tpaRequests.isEmpty()) {
            tpaRequests.entrySet().removeIf(e -> {
                TpaRequest req = e.getValue();
                req.ticksLeft--;
                if (req.ticksLeft > 0) return false;
                ServerPlayer from = server.getPlayerList().getPlayer(req.from);
                ServerPlayer to = server.getPlayerList().getPlayer(e.getKey());
                if (from != null) {
                    from.sendSystemMessage(Component.literal(
                            "§c[传送] 发往 " + nameOf(to, e.getKey()) + " 的请求已超时。"));
                }
                if (to != null) {
                    to.sendSystemMessage(Component.literal(
                            "§c[传送] 来自 " + nameOf(from, req.from) + " 的请求已超时。"));
                }
                return true;
            });
        }
    }

    /* ===================== vote ===================== */

    public static String startVote(ServerPlayer player, String type) {
        MinecraftServer server = player.server;
        if (session != null) {
            String cur = "restart".equals(session.type) ? "重启" : "清怪";
            return "§c已有进行中的" + cur + "投票！输入 /vote yes 同意";
        }
        if (!"restart".equals(type) && !"killall".equals(type)) {
            return "§c未知投票类型。";
        }

        int online = server.getPlayerList().getPlayerCount();
        String desc = "restart".equals(type) ? "服务器重启" : "清怪";
        if (online < 2) {
            broadcast(server, "§a[投票] 单人模式，直接执行" + desc + "...");
            scheduleExecute(server, type, 1);
            return "§a单人模式，直接执行...";
        }

        session = new VoteSession();
        session.type = type;
        session.initiator = player.getUUID();
        session.agreed.add(player.getUUID());
        session.deadlineTick = server.getTickCount() + VOTE_SECONDS * 20;
        session.lastAnnouncedLeft = -1;

        int need = needVotes(online);
        broadcast(server, "§e[投票] §b" + player.getGameProfile().getName()
                + " §f发起了" + desc + "投票！");
        broadcast(server, "§e[投票] 输入 §a/vote yes §f同意，输入 §c/vote no §f否决，需 §c"
                + need + " §f票");
        broadcast(server, "§e[投票] 倒计时：§c" + VOTE_SECONDS + " §f秒");
        return "§a已发起" + desc + "投票。";
    }

    public static String voteYes(ServerPlayer player) {
        MinecraftServer server = player.server;
        if (session == null) return "§c当前没有进行中的投票。";
        UUID id = player.getUUID();
        if (session.agreed.contains(id)) return "§c你已经投过同意票了！";

        session.agreed.add(id);
        int need = needVotes(server.getPlayerList().getPlayerCount());
        int agreed = countOnlineAgreed(server);
        if (agreed >= need) {
            passVote(server);
            return "§a已同意！投票通过。";
        }
        return "§a已同意！当前进度：" + agreed + "/" + need;
    }

    public static String voteNo(ServerPlayer player) {
        MinecraftServer server = player.server;
        if (session == null) return "§c当前没有进行中的投票。";
        UUID id = player.getUUID();
        if (session.agreed.contains(id)) {
            return "§c你已投过同意票，不能再否决。";
        }
        if (session.vetoed.contains(id)) return "§c你已经投过否决票了！";

        session.vetoed.add(id);
        broadcast(server, "§c[投票] §b" + player.getGameProfile().getName()
                + " §f投了否决票，投票已取消！");
        clearSession();
        broadcast(server, "§c[投票] 投票已被否决。");
        return "§c已否决。";
    }

    private static void passVote(MinecraftServer server) {
        if (session == null) return;
        String type = session.type;
        String action = "restart".equals(type) ? "服务器重启" : "清怪";
        clearSession();
        broadcast(server, "§a[投票] " + action + "投票通过！3秒后执行...");
        scheduleExecute(server, type, EXECUTE_DELAY_TICKS);
    }

    private static void scheduleExecute(MinecraftServer server, String type, int delayTicks) {
        pendingExecuteType = type;
        pendingExecuteAt = server.getTickCount() + Math.max(1, delayTicks);
    }

    private static void executeAction(String type, MinecraftServer server) {
        if ("restart".equals(type)) {
            broadcast(server, "§c[投票] 正在停止服务器...");
            server.getCommands().performPrefixedCommand(
                    server.createCommandSourceStack().withSuppressedOutput(), "stop");
        } else if ("killall".equals(type)) {
            server.getCommands().performPrefixedCommand(
                    server.createCommandSourceStack().withSuppressedOutput(), "cai kill-all");
            broadcast(server, "§a[投票] 已执行清怪。");
        }
    }

    private static void clearSession() {
        session = null;
    }

    private static int needVotes(int online) {
        return Math.max(1, (int) Math.ceil(online * NEED_PERCENT));
    }

    private static int countOnlineAgreed(MinecraftServer server) {
        if (session == null) return 0;
        int n = 0;
        for (UUID id : session.agreed) {
            if (server.getPlayerList().getPlayer(id) != null) n++;
        }
        return n;
    }

    private static void pruneOfflineAgreed(MinecraftServer server) {
        if (session == null) return;
        session.agreed.removeIf(id -> server.getPlayerList().getPlayer(id) == null);
    }

    /* ===================== TPA ===================== */

    public static String startTpa(ServerPlayer from, ServerPlayer target) {
        if (target == null) return "§c目标玩家不存在！";
        if (from.getUUID().equals(target.getUUID())) return "§c你不能传送到自己身边！";

        UUID toId = target.getUUID();
        if (tpaRequests.containsKey(toId)) {
            return "§c该玩家已有待处理的传送请求！";
        }
        for (TpaRequest req : tpaRequests.values()) {
            if (req.from.equals(from.getUUID())) {
                return "§c你已有一个待处理的传送请求，请先等待对方回应！";
            }
        }

        tpaRequests.put(toId, new TpaRequest(from.getUUID(), TPA_TIMEOUT_TICKS));
        target.sendSystemMessage(Component.literal(
                "§e[传送] §b" + from.getGameProfile().getName() + " §f请求传送到你这里！"));
        target.sendSystemMessage(Component.literal(
                "§e[传送] 输入 §a/vote tpaccept §f同意，§c/vote tpdeny §f拒绝，§c30分钟 §f内有效"));
        return "§a已向 §b" + target.getGameProfile().getName() + " §a发起传送请求，等待对方同意...";
    }

    public static String acceptTpa(ServerPlayer to) {
        MinecraftServer server = to.server;
        TpaRequest req = tpaRequests.remove(to.getUUID());
        if (req == null) return "§c你没有待处理的传送请求。";

        ServerPlayer from = server.getPlayerList().getPlayer(req.from);
        if (from == null) return "§c请求者已离线，请求已取消。";

        from.teleportTo(to.serverLevel(), to.getX(), to.getY(), to.getZ(),
                from.getYRot(), from.getXRot());
        broadcast(server, "§a[传送] §b" + from.getGameProfile().getName()
                + " §f已传送到 §b" + to.getGameProfile().getName() + " §f身边！");
        return "§a已接受传送请求。";
    }

    public static String denyTpa(ServerPlayer to) {
        TpaRequest req = tpaRequests.remove(to.getUUID());
        if (req == null) return "§c你没有待处理的传送请求。";

        ServerPlayer from = to.server.getPlayerList().getPlayer(req.from);
        if (from != null) {
            from.sendSystemMessage(Component.literal(
                    "§c[传送] " + to.getGameProfile().getName() + " 拒绝了你的传送请求。"));
        }
        return "§c已拒绝传送请求。";
    }

    /* ===================== shiptp ===================== */

    public static String startShiptp(ServerPlayer player, String shipName) {
        if (shipName == null || shipName.isBlank()) return "§c请输入船只名称。";
        String name = shipName.trim();
        if (!VS2ReflectionHelper.isVS2Present()) return "§cValkyrien Skies 未加载。";

        long now = System.currentTimeMillis();
        Long last = shiptpCooldowns.get(player.getUUID());
        if (last != null) {
            long elapsed = now - last;
            if (elapsed < SHIPTP_COOLDOWN_MS) {
                long remaining = SHIPTP_COOLDOWN_MS - elapsed;
                long remainingMin = (remaining + 59_999L) / 60_000L;
                long remainingSec = (remaining + 999L) / 1000L;
                if (remainingMin >= 1) {
                    return "§c船只传送冷却中，剩余 §c" + remainingMin + " §f分钟。";
                }
                return "§c船只传送冷却中，剩余 §c" + remainingSec + " §f秒。";
            }
        }

        ServerLevel level = player.serverLevel();
        Vec3 dest = player.position().add(0, 20, 0);
        if (!VS2ShipOps.isReasonableWorldPos(dest)) {
            return "§c当前位置不允许传送船只（可能在船坞区）。";
        }

        Object ship = findNearestShipByName(level, name, player.position());
        if (ship == null) {
            return "§c未找到名为 §b" + name + " §c的船只。";
        }

        boolean ok = VS2ShipOps.teleportShip(level, ship, dest);
        if (!ok) {
            return "§c船只传送失败，未进入冷却。";
        }

        shiptpCooldowns.put(player.getUUID(), now);
        return "§a已将船只 §b" + name + " §a传送至你上方 20 格处。";
    }

    private static Object findNearestShipByName(ServerLevel level, String name, Vec3 near) {
        List<Object> ships = VS2ReflectionHelper.getAllShips(level);
        Object best = null;
        double bestDist = Double.MAX_VALUE;
        for (Object ship : ships) {
            String slug = VS2ReflectionHelper.getShipSlug(ship);
            if (slug == null || slug.isBlank()) continue;
            if (!slug.equalsIgnoreCase(name)) continue;
            Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
            double d = pos == null ? Double.MAX_VALUE : pos.distanceToSqr(near);
            if (d < bestDist) {
                bestDist = d;
                best = ship;
            }
        }
        return best;
    }

    /* ===================== utils ===================== */

    private static void broadcast(MinecraftServer server, String msg) {
        server.getPlayerList().broadcastSystemMessage(Component.literal(msg), false);
    }

    private static String nameOf(ServerPlayer p, UUID id) {
        if (p != null) return p.getGameProfile().getName();
        return id.toString().substring(0, 8);
    }

    private static final class VoteSession {
        String type;
        UUID initiator;
        final Set<UUID> agreed = new HashSet<>();
        final Set<UUID> vetoed = new HashSet<>();
        int deadlineTick;
        int lastAnnouncedLeft = -1;
    }

    private static final class TpaRequest {
        final UUID from;
        int ticksLeft;

        TpaRequest(UUID from, int ticksLeft) {
            this.from = from;
            this.ticksLeft = ticksLeft;
        }
    }
}

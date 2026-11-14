package com.yourname.radaraddon.roulette;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.network.NetworkGuards;
import com.yourname.radaraddon.roulette.net.RouletteNetwork;
import com.yourname.radaraddon.roulette.net.RouletteStatePacket;
import com.yourname.radaraddon.shipyard.ChequeCurrency;
import com.yourname.radaraddon.shipyard.PlayerYardProfile;
import com.yourname.radaraddon.shipyard.ShipYardSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 服务端：每个玩家最多一局（内存，不存档）。下注开局时扣（货款余额 + 背包支票），赢了发 stake × WIN_MULT；
 * 认输、下线、停服判负不退。米露每 DEALER_STEP_TICKS 走一步。全部在服务端线程。
 */
public final class RouletteOps {

    private static final Map<UUID, RouletteGame> GAMES = new HashMap<>();
    private static final Map<UUID, Integer> NEXT = new HashMap<>();
    private static int now;

    private RouletteOps() {}

    public static void handle(ServerPlayer p, RouletteOp op, int arg, BlockPos hall) {
        if (p == null || op == null) return;
        RouletteGame g = GAMES.get(p.getUUID());
        String notice = "";
        switch (op) {
            case SYNC -> { }
            case START -> {
                ShipYardSavedData yard = ShipYardSavedData.get(p.server);
                PlayerYardProfile acct = yard.profile(p.getUUID());
                int bet = RouletteRules.bet(arg);
                boolean near = hall != null && !BlockPos.ZERO.equals(hall) && NetworkGuards.requireNearBlock(p, hall, RouletteConfig.HALL_RANGE)
                        && p.level().getBlockState(hall).is(RadarAddonMod.COMPANY_HALL.get());
                String err = RouletteRules.startCheck(g != null && !g.over, near, bet, ChequeCurrency.payable(acct, p));
                if (err == null && !ChequeCurrency.pay(acct, p, bet)) err = "§c扣券失败，请整理背包后再试";
                if (err != null) {
                    notice = err;
                } else {
                    yard.setDirty();
                    g = new RouletteGame(bet, p.getRandom().nextLong() ^ System.nanoTime());
                    GAMES.put(p.getUUID(), g);
                    RadarAddonMod.LOGGER.info("[Roulette] {} sat down, stake {}", p.getGameProfile().getName(), bet);
                }
            }
            case SHOOT_SELF, SHOOT_OTHER -> {
                if (g == null) notice = "§e没有进行中的对局";
                else {
                    String e = g.shoot(RouletteGame.PLAYER, op == RouletteOp.SHOOT_SELF);
                    if (e != null) notice = "§e" + e;
                }
            }
            case ITEM -> {
                if (g == null) notice = "§e没有进行中的对局";
                else {
                    String e = g.useItem(RouletteGame.PLAYER, arg);
                    if (e != null) notice = "§e" + e;
                }
            }
            case QUIT -> {
                if (g != null) g.quit(RouletteGame.PLAYER);
            }
        }
        if (g != null && !g.over && g.turn == RouletteGame.DEALER) NEXT.putIfAbsent(p.getUUID(), now + RouletteConfig.DEALER_STEP_TICKS);
        send(p, g, notice);
        if (g != null && g.over) settle(p, g);
    }

    /** 服务端每 tick。 */
    public static void tick(MinecraftServer server) {
        now++;
        if (GAMES.isEmpty()) return;
        for (Map.Entry<UUID, RouletteGame> e : new HashMap<>(GAMES).entrySet()) {
            RouletteGame g = e.getValue();
            if (g.over || g.turn != RouletteGame.DEALER) {
                NEXT.remove(e.getKey());
                continue;
            }
            Integer at = NEXT.get(e.getKey());
            if (at == null) {
                NEXT.put(e.getKey(), now + RouletteConfig.DEALER_STEP_TICKS);
                continue;
            }
            if (now < at) continue;
            NEXT.remove(e.getKey());
            g.dealerStep();
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p == null) continue;
            send(p, g, "");
            if (g.over) settle(p, g);
            else if (g.turn == RouletteGame.DEALER) NEXT.put(e.getKey(), now + RouletteConfig.DEALER_STEP_TICKS);
        }
    }

    private static void settle(ServerPlayer p, RouletteGame g) {
        GAMES.remove(p.getUUID(), g);
        NEXT.remove(p.getUUID());
        int pay = g.payout();
        if (pay > 0) ChequeCurrency.giveChequePoints(p, pay);
        RadarAddonMod.LOGGER.info("[Roulette] {} {} (stake {}, paid {})", p.getGameProfile().getName(),
                g.winner == RouletteGame.PLAYER ? "won" : "lost", g.stake, pay);
    }

    private static void send(ServerPlayer p, RouletteGame g, String notice) {
        long balance = ChequeCurrency.payable(ShipYardSavedData.get(p.server).profile(p.getUUID()), p);
        RouletteView v = g == null ? RouletteView.idle(balance, notice) : RouletteView.of(g, balance, notice);
        RouletteNetwork.sendTo(p, new RouletteStatePacket(v));
    }

    /** 下线：判负，下注不退。 */
    public static void forfeit(UUID player) {
        RouletteGame g = GAMES.remove(player);
        NEXT.remove(player);
        if (g != null && !g.over) {
            g.quit(RouletteGame.PLAYER);
            RadarAddonMod.LOGGER.info("[Roulette] {} left mid-game, stake {} kept by the house", player, g.stake);
        }
    }

    /** 停服：全部判负、清空。 */
    public static void clear() {
        for (UUID u : new HashMap<>(GAMES).keySet()) forfeit(u);
        GAMES.clear();
        NEXT.clear();
    }
}

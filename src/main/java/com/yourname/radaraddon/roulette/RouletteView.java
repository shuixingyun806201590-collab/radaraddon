package com.yourname.radaraddon.roulette;

import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.List;

/**
 * 发给客户端的“玩家能看到的”对局状态（不含未揭示的弹序）。顶层类（网络字段）。
 */
public final class RouletteView {

    public boolean active;
    public boolean over;
    public int winner = -1;
    public int stake;
    public int payout;
    /** 玩家可用余额（货款余额 + 背包支票），下注页显示。 */
    public long balance;
    public final int[] hp = new int[2];
    public int maxHp = RouletteConfig.HP;
    public int shellsLeft, liveLeft, blankLeft, loadLive, loadBlank;
    /** 玩家知道当前这发：-1 不知道，0 空包，1 实弹。 */
    public int knownCurrent = -1;
    /** 玩家知道的后续弹位：{偏移, 实?1:0}。 */
    public final List<int[]> ahead = new ArrayList<>();
    public final List<RouletteItem> playerItems = new ArrayList<>();
    public final List<RouletteItem> dealerItems = new ArrayList<>();
    public final boolean[] overload = new boolean[2];
    public int turn;
    public String face = "idle", line = "";
    public final List<String> log = new ArrayList<>();
    public int lastShooter = -1, lastTarget = -1, lastDamage;
    public boolean lastLive;
    public long seq;
    /** 服务端回的提示（下注失败等），空 = 无。 */
    public String notice = "";

    public static RouletteView idle(long balance, String notice) {
        RouletteView v = new RouletteView();
        v.balance = balance;
        v.notice = notice == null ? "" : notice;
        return v;
    }

    public static RouletteView of(RouletteGame g, long balance, String notice) {
        RouletteView v = new RouletteView();
        v.active = true;
        v.over = g.over;
        v.winner = g.winner;
        v.stake = g.stake;
        v.payout = g.payout();
        v.balance = balance;
        v.hp[0] = g.hp[0];
        v.hp[1] = g.hp[1];
        v.shellsLeft = g.shellsLeft();
        v.liveLeft = g.liveLeft();
        v.blankLeft = g.blankLeft();
        v.loadLive = g.loadLive;
        v.loadBlank = g.loadBlank;
        Boolean k = g.knownCurrent(RouletteGame.PLAYER);
        v.knownCurrent = k == null ? -1 : (k ? 1 : 0);
        v.ahead.addAll(g.knownAhead(RouletteGame.PLAYER));
        v.playerItems.addAll(g.items[RouletteGame.PLAYER]);
        v.dealerItems.addAll(g.items[RouletteGame.DEALER]);
        v.overload[0] = g.overload[0];
        v.overload[1] = g.overload[1];
        v.turn = g.turn;
        v.face = g.face;
        v.line = g.line;
        v.log.addAll(g.log);
        v.lastShooter = g.lastShooter;
        v.lastTarget = g.lastTarget;
        v.lastDamage = g.lastDamage;
        v.lastLive = g.lastLive;
        v.seq = g.seq;
        v.notice = notice == null ? "" : notice;
        return v;
    }

    public void write(FriendlyByteBuf b) {
        b.writeBoolean(active);
        b.writeBoolean(over);
        b.writeVarInt(winner + 1);
        b.writeVarInt(stake);
        b.writeVarInt(payout);
        b.writeLong(balance);
        b.writeVarInt(hp[0]);
        b.writeVarInt(hp[1]);
        b.writeVarInt(maxHp);
        b.writeVarInt(shellsLeft);
        b.writeVarInt(liveLeft);
        b.writeVarInt(blankLeft);
        b.writeVarInt(loadLive);
        b.writeVarInt(loadBlank);
        b.writeVarInt(knownCurrent + 1);
        b.writeVarInt(ahead.size());
        for (int[] a : ahead) {
            b.writeVarInt(a[0]);
            b.writeVarInt(a[1]);
        }
        writeItems(b, playerItems);
        writeItems(b, dealerItems);
        b.writeBoolean(overload[0]);
        b.writeBoolean(overload[1]);
        b.writeVarInt(turn);
        b.writeUtf(face, 32);
        b.writeUtf(line, 120);
        b.writeVarInt(log.size());
        for (String s : log) b.writeUtf(s, 120);
        b.writeVarInt(lastShooter + 1);
        b.writeVarInt(lastTarget + 1);
        b.writeVarInt(lastDamage);
        b.writeBoolean(lastLive);
        b.writeLong(seq);
        b.writeUtf(notice, 120);
    }

    public static RouletteView read(FriendlyByteBuf b) {
        RouletteView v = new RouletteView();
        v.active = b.readBoolean();
        v.over = b.readBoolean();
        v.winner = b.readVarInt() - 1;
        v.stake = b.readVarInt();
        v.payout = b.readVarInt();
        v.balance = b.readLong();
        v.hp[0] = b.readVarInt();
        v.hp[1] = b.readVarInt();
        v.maxHp = b.readVarInt();
        v.shellsLeft = b.readVarInt();
        v.liveLeft = b.readVarInt();
        v.blankLeft = b.readVarInt();
        v.loadLive = b.readVarInt();
        v.loadBlank = b.readVarInt();
        v.knownCurrent = b.readVarInt() - 1;
        int n = b.readVarInt();
        if (n < 0 || n > RouletteConfig.MAX_SHELLS) throw new IllegalArgumentException("roulette ahead " + n);
        for (int i = 0; i < n; i++) v.ahead.add(new int[]{b.readVarInt(), b.readVarInt()});
        readItems(b, v.playerItems);
        readItems(b, v.dealerItems);
        v.overload[0] = b.readBoolean();
        v.overload[1] = b.readBoolean();
        v.turn = b.readVarInt();
        v.face = b.readUtf(32);
        v.line = b.readUtf(120);
        int ln = b.readVarInt();
        if (ln < 0 || ln > 6) throw new IllegalArgumentException("roulette log " + ln);
        for (int i = 0; i < ln; i++) v.log.add(b.readUtf(120));
        v.lastShooter = b.readVarInt() - 1;
        v.lastTarget = b.readVarInt() - 1;
        v.lastDamage = b.readVarInt();
        v.lastLive = b.readBoolean();
        v.seq = b.readLong();
        v.notice = b.readUtf(120);
        return v;
    }

    private static void writeItems(FriendlyByteBuf b, List<RouletteItem> items) {
        b.writeVarInt(items.size());
        for (RouletteItem it : items) b.writeEnum(it);
    }

    private static void readItems(FriendlyByteBuf b, List<RouletteItem> out) {
        int n = b.readVarInt();
        if (n < 0 || n > RouletteConfig.MAX_ITEMS) throw new IllegalArgumentException("roulette items " + n);
        for (int i = 0; i < n; i++) out.add(b.readEnum(RouletteItem.class));
    }
}

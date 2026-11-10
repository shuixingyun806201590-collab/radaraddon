package com.yourname.radaraddon.roulette;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * ROULETTE-1「磷光轮盘」一局（纯 Java，服务端权威，离线可测）。
 * 0 = 玩家，1 = 庄家米露。弹序只在这里；客户端只拿 {@link RouletteView}。
 */
public final class RouletteGame {

    public static final int PLAYER = 0, DEALER = 1;

    private final Random rng;
    public final int stake;
    private boolean[] shells = new boolean[0];
    private int idx;
    /** 本次装弹公布的实/空数。 */
    public int loadLive, loadBlank;
    public final int[] hp = {RouletteConfig.HP, RouletteConfig.HP};
    @SuppressWarnings("unchecked")
    public final List<RouletteItem>[] items = new List[]{new ArrayList<RouletteItem>(), new ArrayList<RouletteItem>()};
    public final boolean[] overload = new boolean[2];
    /** 各方知道的弹位（绝对下标 → 实弹?），换弹匣清空。 */
    @SuppressWarnings("unchecked")
    private final Map<Integer, Boolean>[] known = new Map[]{new HashMap<Integer, Boolean>(), new HashMap<Integer, Boolean>()};
    public int turn = PLAYER;
    public boolean over;
    public int winner = -1;
    public int loads;
    public int steps;
    /** 最近事件（给界面），最多 6 行。 */
    public final Deque<String> log = new ArrayDeque<>();
    /** 米露当前表情（GalPortraits id）与台词。 */
    public String face = "idle", line = "";
    /** 最近一枪：谁开、打谁、实弹、伤害；seq 每个事件 +1（界面据此播放效果）。 */
    public int lastShooter = -1, lastTarget = -1, lastDamage;
    public boolean lastLive;
    public long seq;

    public RouletteGame(int stake, long seed) {
        this.stake = stake;
        this.rng = new Random(seed);
        load();
        say("smirk", pick("来，赌一把。弹匣里有实有空——我可不会告诉你顺序。", "下注了就别想反悔。你先来。", "放松点，只是信号，不是命。大概吧。"));
    }

    // ------------------------------------------------------------------ 弹匣

    private void load() {
        int n = RouletteConfig.MIN_SHELLS + rng.nextInt(RouletteConfig.MAX_SHELLS - RouletteConfig.MIN_SHELLS + 1);
        int live = 1 + rng.nextInt(n - 1);
        shells = new boolean[n];
        for (int i = 0; i < live; i++) shells[i] = true;
        for (int i = n - 1; i > 0; i--) {
            int j = rng.nextInt(i + 1);
            boolean t = shells[i];
            shells[i] = shells[j];
            shells[j] = t;
        }
        idx = 0;
        loadLive = live;
        loadBlank = n - live;
        known[0].clear();
        known[1].clear();
        loads++;
        RouletteItem[] all = RouletteItem.values();
        for (int side = 0; side < 2; side++) {
            for (int k = 0; k < RouletteConfig.ITEMS_PER_LOAD && items[side].size() < RouletteConfig.MAX_ITEMS; k++) {
                items[side].add(all[rng.nextInt(all.length)]);
            }
        }
        log("装弹：" + live + " 实 · " + (n - live) + " 空");
    }

    public int shellsLeft() {
        return shells.length - idx;
    }

    public int liveLeft() {
        int n = 0;
        for (int i = idx; i < shells.length; i++) if (shells[i]) n++;
        return n;
    }

    public int blankLeft() {
        return shellsLeft() - liveLeft();
    }

    /** 这一方知道当前这发是什么：null 不知道。 */
    public Boolean knownCurrent(int side) {
        return known[side].get(idx);
    }

    /** 这一方知道的后续弹位：{距当前的偏移, 实?1:0}。 */
    public List<int[]> knownAhead(int side) {
        List<int[]> out = new ArrayList<>();
        for (Map.Entry<Integer, Boolean> e : known[side].entrySet()) {
            int off = e.getKey() - idx;
            if (off > 0) out.add(new int[]{off, e.getValue() ? 1 : 0});
        }
        out.sort((a, b) -> Integer.compare(a[0], b[0]));
        return out;
    }

    // ------------------------------------------------------------------ 动作

    /** @return 错误信息，null = 成功 */
    public String shoot(int side, boolean self) {
        if (over) return "这局已经结束";
        if (turn != side) return "还没轮到你";
        if (shellsLeft() <= 0) load();
        boolean live = shells[idx];
        int target = self ? side : 1 - side;
        int dmg = live ? (overload[side] ? 2 : 1) : 0;
        overload[side] = false;
        idx++;
        hp[target] = Math.max(0, hp[target] - dmg);
        lastShooter = side;
        lastTarget = target;
        lastLive = live;
        lastDamage = dmg;
        seq++;
        steps++;
        log((side == PLAYER ? "你" : "米露") + "朝" + (self ? "自己" : (side == PLAYER ? "米露" : "你")) + "开枪——"
                + (live ? "实弹，-" + dmg : "空包"));
        react(side, self, live);
        if (hp[target] <= 0) {
            finish(1 - target);
            return null;
        }
        if (!(self && !live)) turn = 1 - side;
        if (shellsLeft() <= 0) load();
        if (steps >= RouletteConfig.MAX_STEPS) finish(hp[PLAYER] > hp[DEALER] ? PLAYER : DEALER);
        return null;
    }

    /** @return 错误信息，null = 成功 */
    public String useItem(int side, int index) {
        if (over) return "这局已经结束";
        if (turn != side) return "还没轮到你";
        if (index < 0 || index >= items[side].size()) return "没有这个道具";
        RouletteItem it = items[side].get(index);
        if (it == RouletteItem.REPAIR && hp[side] >= RouletteConfig.HP) return "信号已满";
        if (it == RouletteItem.OVERLOAD && overload[side]) return "已经过载了";
        items[side].remove(index);
        steps++;
        seq++;
        String who = side == PLAYER ? "你" : "米露";
        switch (it) {
            case SCAN -> {
                known[side].put(idx, shells[idx]);
                log(who + "用了雷达扫描" + (side == PLAYER ? "：当前是" + (shells[idx] ? "实弹" : "空包") : ""));
            }
            case EJECT -> {
                boolean live = shells[idx];
                idx++;
                log(who + "抛壳——退出一发" + (live ? "实弹" : "空包"));
                if (shellsLeft() <= 0) load();
            }
            case OVERLOAD -> {
                overload[side] = true;
                log(who + "过载了枪管：下一枪实弹伤害 2");
            }
            case REPAIR -> {
                hp[side] = Math.min(RouletteConfig.HP, hp[side] + 1);
                log(who + "抢修，信号 +1");
            }
            case ECHO -> {
                List<Integer> unknown = new ArrayList<>();
                for (int i = idx + 1; i < shells.length; i++) if (!known[side].containsKey(i)) unknown.add(i);
                if (unknown.isEmpty()) {
                    log(who + "用了回声定位，但后面没有新东西");
                } else {
                    int pos = unknown.get(rng.nextInt(unknown.size()));
                    known[side].put(pos, shells[pos]);
                    log(who + "用了回声定位" + (side == PLAYER ? "：往后第 " + (pos - idx + 1) + " 发是" + (shells[pos] ? "实弹" : "空包") : ""));
                }
            }
        }
        if (side == DEALER) say("smirk", pick("让我看看……", "工具也是实力的一部分。", "嗯哼。"));
        if (steps >= RouletteConfig.MAX_STEPS) finish(hp[PLAYER] > hp[DEALER] ? PLAYER : DEALER);
        return null;
    }

    public void quit(int side) {
        if (over) return;
        log((side == PLAYER ? "你" : "米露") + "认输");
        finish(1 - side);
    }

    private void finish(int win) {
        over = true;
        winner = win;
        seq++;
        if (win == PLAYER) {
            say("wry", pick("……算你运气好。钱拿走，下次可没这么便宜。", "哼，这把让你了。", "不错嘛。别得意太久。"));
            log("你赢了：+" + payout() + " 券");
        } else {
            say("shade_sneer", pick("信号归零。下注归我了。", "别哭，下次带多点钱来。", "这就是赌桌。"));
            log("米露赢了");
        }
    }

    /** 赢了返还的券（含本金）；输了 0。 */
    public int payout() {
        return over && winner == PLAYER ? (int) Math.round(stake * RouletteConfig.WIN_MULT) : 0;
    }

    // ------------------------------------------------------------------ 米露

    /**
     * 米露这一步做什么：{op, arg}，op 为 RouletteOp.SHOOT_SELF / SHOOT_OTHER / ITEM。只看自己知道的信息和公开的剩余数。
     */
    public int[] dealerDecide() {
        List<RouletteItem> mine = items[DEALER];
        Boolean k = knownCurrent(DEALER);
        int rep = mine.indexOf(RouletteItem.REPAIR);
        if (rep >= 0 && hp[DEALER] < RouletteConfig.HP) return new int[]{RouletteOp.ITEM.ordinal(), rep};
        int scan = mine.indexOf(RouletteItem.SCAN);
        if (k == null && scan >= 0 && shellsLeft() > 1 && liveLeft() > 0 && blankLeft() > 0) return new int[]{RouletteOp.ITEM.ordinal(), scan};
        if (k == null) k = liveLeft() == 0 ? Boolean.FALSE : (blankLeft() == 0 ? Boolean.TRUE : null);
        int ov = mine.indexOf(RouletteItem.OVERLOAD);
        if (Boolean.TRUE.equals(k) && ov >= 0 && !overload[DEALER]) return new int[]{RouletteOp.ITEM.ordinal(), ov};
        int ej = mine.indexOf(RouletteItem.EJECT);
        if (k == null && ej >= 0 && liveLeft() * 2 > shellsLeft() && hp[DEALER] == 1) return new int[]{RouletteOp.ITEM.ordinal(), ej};
        int echo = mine.indexOf(RouletteItem.ECHO);
        if (echo >= 0 && shellsLeft() > 2 && knownAhead(DEALER).isEmpty()) return new int[]{RouletteOp.ITEM.ordinal(), echo};
        boolean other;
        if (k != null) other = k;
        else other = liveLeft() * 2 >= shellsLeft();
        return new int[]{(other ? RouletteOp.SHOOT_OTHER : RouletteOp.SHOOT_SELF).ordinal(), 0};
    }

    /** 米露走一步（服务端节奏器调用）。 */
    public void dealerStep() {
        if (over || turn != DEALER) return;
        int[] d = dealerDecide();
        if (d[0] == RouletteOp.ITEM.ordinal()) {
            if (useItem(DEALER, d[1]) == null) return;
        }
        shoot(DEALER, d[0] == RouletteOp.SHOOT_SELF.ordinal());
    }

    // ------------------------------------------------------------------ 台词

    private void react(int side, boolean self, boolean live) {
        if (side == DEALER) {
            if (!self && live) say("smirk", pick("砰。疼吗？", "抱歉啦～", "这一发是给你的。"));
            else if (!self) say("wonder", pick("哎？空的。", "嘁，运气。"));
            else if (live) say("dislike", pick("……啧。", "好痛……算我失误。"));
            else say("smile", pick("空的。还是我的回合。", "看吧，我就知道。"));
        } else {
            if (!self && live) say(hp[DEALER] <= 1 ? "shade_yandere" : "talk_pout", pick("你还真敢啊。", "……记住了。", "喂！"));
            else if (!self) say("smirk", pick("空包。轮到我了。", "哈，打偏了心。"));
            else if (live) say("gentle", pick("别逞强嘛。", "自己打自己？有意思。"));
            else say("brow_open", pick("哦？赌对了。", "胆子不小。"));
        }
    }

    private void say(String f, String l) {
        face = f;
        line = l;
    }

    private String pick(String... s) {
        return s[rng.nextInt(s.length)];
    }

    private void log(String s) {
        log.addLast(s);
        while (log.size() > 6) log.removeFirst();
    }

    /** 测试用：看底牌（服务端/离线检查，绝不发给客户端）。 */
    boolean[] shellsForTest() {
        return shells.clone();
    }

    int indexForTest() {
        return idx;
    }
}

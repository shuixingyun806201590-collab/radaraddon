package com.yourname.radaraddon.campaign.city;

/**
 * PL-016 S4b diagnostics (integration 11-06: "城市防空不开火", and not one line in the log said why): why a town's guns hold fire,
 * in the order CampaignCityFlak decides it, and the counts of a five-minute window, for one log line a town at most every
 * {@link #EVERY} ticks ("town N flak: guns X built Y, firing=否（原因）"). Pure: no game class.
 */
public final class CityFlakVerdict {
    private CityFlakVerdict() {}

    /** One line a town at most this often (ticks: five minutes). */
    public static final long EVERY = 5 * 60 * 20;
    /**
     * A window's counters: steps the town was active; gun-steps with a target; rounds out; rounds the mods would not make; a friendly
     * in the line; no target: no players' aircraft in reach, too low, out of sight, under 35 degrees up (user 11-06); held fire: the
     * round's path meets blocks near the gun or on the way, or runs through a chunk that is not ticking; gun-steps the gun's own chunk
     * was not ticking (no fire, no count: user 11-06, rounds piled up there and all flew at once when a player came back).
     */
    public static final int STEPS = 0, AIMED = 1, SHOT = 2, FAILED = 3, FRIENDLY = 4, NO_AIR = 5, LOW = 6, BLOCKED = 7, ANGLE = 8, PATH = 9,
            PATH_IDLE = 10, IDLE = 11, N = 12;

    /**
     * Why the town does not fire (null: it fires): its guns not known yet, none, none built; taken by the players; a scenery town
     * (neither the capital nor its zone's main town); a main town neither besieged nor provoked; nobody near.
     */
    public static String why(boolean known, int guns, int built, boolean taken, boolean capital, boolean main, boolean besieged,
                             boolean provoked, boolean playerNear) {
        if (!known) return "炮位还没查明";
        if (guns == 0) return "没有炮";
        if (built == 0) return "炮还没建成";
        if (taken) return "已被玩家占领";
        if (!capital && !main) return "布景城镇（不是首都，也不是本区主城）";
        if (!capital && !besieged && !provoked) return "主城没被围攻，2 分钟内也没被惹";
        if (!playerNear) return "近处没有玩家";
        return null;
    }

    /** A line is due: none yet, or the last one EVERY ticks ago. */
    public static boolean due(long now, long last) {
        return last == Long.MIN_VALUE || now - last >= EVERY;
    }

    /** The line: "town N flak: guns X built Y, firing=是/否（原因）", the window's counts when it was active, the players near. */
    public static String line(int town, int guns, int built, String why, int[] c, int near, int onFoot, int exempt) {
        StringBuilder sb = new StringBuilder("town ").append(town).append(" flak: guns ").append(guns).append(" built ").append(built)
                .append(", firing=").append(why == null ? "是" : "否（" + why + "）");
        if (c != null && c[STEPS] > 0)
            sb.append("; 5 分钟内开火 ").append(c[SHOT]).append(" 发（弹没造出来 ").append(c[FAILED]).append("），有目标 ").append(c[AIMED])
              .append(" 次；没目标：射程内没有玩家飞机 ").append(c[NO_AIR]).append(" / 太低 ").append(c[LOW]).append(" / 被挡 ").append(c[BLOCKED])
              .append(" / 仰角不足 35° ").append(c[ANGLE]).append("；友方挡线 ").append(c[FRIENDLY]).append("；弹道被挡 ").append(c[PATH])
              .append(" / 弹道过未加载区块 ").append(c[PATH_IDLE]).append("；炮位区块未加载 ").append(c[IDLE]);
        sb.append("; 近处玩家 ").append(near);
        if (near > 0) sb.append("（不在载具里 ").append(onFoot).append("，创造/旁观不打 ").append(exempt).append("）");
        return sb.toString();
    }
}

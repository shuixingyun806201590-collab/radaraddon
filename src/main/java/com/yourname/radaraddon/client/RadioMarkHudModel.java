package com.yourname.radaraddon.client;

import com.yourname.radaraddon.radionet.RadioMarkSnap;

import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * 屏幕上的电台标记（RW-2，用户 11-05："像战术小队 / 战争附言一样的目标点标记，标记了给一个 ta 的音效"）的纯规则：
 * 哪些标记画、距离文字、准星附近的放大、"ta"只在我刚标出的那一刻响一次。不引用 Minecraft 类型，离线可测。顶层类。
 */
public final class RadioMarkHudModel {
    /** 超过这么远（格）不画（服务端标点也只到 2100）。 */
    public static final double MAX_DIST = 3000.0;
    /** 屏幕上离准星这么近（GUI 像素）的标记放大并写出代号 / 类型 / 谁标的。 */
    public static final int FOCUS_PX = 14;
    /** 我的新标记 createdTick 与本地时钟相差不超过这么多 tick 才响（进服 / 重开电台收到的旧标记不响）。 */
    public static final long CUE_WINDOW = 60L;
    /** "ta"：原版石按钮按下声，升调；只给自己听。 */
    public static final float CUE_PITCH = 1.35f, CUE_VOLUME = 0.7f;

    private RadioMarkHudModel() {}

    /** 本网、还在范围内的标记才画。 */
    public static boolean visible(RadioMarkSnap m, int iff, double dist) {
        return m != null && iff > 0 && m.iff == iff && m.code > 0 && Double.isFinite(dist) && dist <= MAX_DIST;
    }

    /** 例："20.4m"（100 格内一位小数）、"320m"、"1.2km"。 */
    public static String distanceText(double dist) {
        if (!(dist >= 0)) return "";
        if (dist < 100) return String.format(Locale.ROOT, "%.1fm", dist);
        if (dist < 1000) return String.format(Locale.ROOT, "%dm", Math.round(dist));
        return String.format(Locale.ROOT, "%.1fkm", dist / 1000.0);
    }

    /** 标记在屏幕上是否就在准星附近。 */
    public static boolean focused(int x, int y, int cx, int cy) {
        return Math.abs(x - cx) <= FOCUS_PX && Math.abs(y - cy) <= FOCUS_PX;
    }

    /** 准星附近时的说明："07 敌 步兵 · 张三"。 */
    public static String focusText(RadioMarkSnap m, String affZh, String fnZh) {
        String who = m.ownerName == null || m.ownerName.isEmpty() ? "" : " · " + m.ownerName;
        String fn = fnZh == null || fnZh.isEmpty() ? "" : " " + fnZh;
        return String.format(Locale.ROOT, "%02d %s%s%s", m.code, affZh, fn, who);
    }

    /** 一个标记实例的键（代号会复用，加上创建时刻区分）。 */
    public static long key(RadioMarkSnap m) {
        return m.createdTick * 1000L + m.code;
    }

    /**
     * 这个标记该不该响"ta"：是我的、第一次见到、而且是刚标出来的（{@link #CUE_WINDOW} 内）。见过的都记进 {@code cued}，
     * 所以同一个标记永远只响一次；别人的标记不响。
     */
    public static boolean cue(RadioMarkSnap m, UUID me, long now, Set<Long> cued) {
        if (m == null || me == null || !me.equals(m.owner) || cued == null) return false;
        if (!cued.add(key(m))) return false;
        return Math.abs(now - m.createdTick) <= CUE_WINDOW;
    }
}

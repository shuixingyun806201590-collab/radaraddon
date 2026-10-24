package com.yourname.radaraddon.campaign.client;

import com.yourname.radaraddon.init.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

import java.util.ArrayList;
import java.util.List;

/**
 * The stronghold contest's voice lines (user 10-24: their own recordings, one event per moment with its takes as variants).
 * One line at a time, in order, on the voice slider; a dispatch line ("派遣…") is dropped rather than queued behind a long
 * backlog, and the same kind of dispatch is said at most once in DISPATCH_GAP. Client only; top-level, no lambdas.
 */
public final class ContestVoice {
    public static final int OPEN = 0, LEVEL_UP = 1, WAVE2 = 2, WAVE3 = 3, WAVE4 = 4, WAVE5 = 5, LOST = 6, WON = 7,
            AIR = 8, HELI = 9, TACTICAL = 10, NAVAL = 11, NODE_EMPTY = 12, KINDS = 13;
    /** Longest take of each line (s), so the next one waits for it; plus a short breath. */
    static final double[] LENGTH = {4.9, 2.2, 4.3, 4.4, 4.4, 5.0, 3.4, 11.1, 2.4, 3.7, 3.8, 3.5, 4.0};
    static final double GAP = .35, DISPATCH_GAP = 45, DISPATCH_BACKLOG = 6;
    private static final List<int[]> QUEUE = new ArrayList<>();
    private static final double[] LAST = new double[KINDS];
    private static double busyUntil = -99;
    /** The line being said, for ContestHud's intercept panel: its kind (-1 none), when it started and how long it runs (s). */
    static int speaking = -1;
    static double speakAt = -99, speakLen;
    /** What the panel shows for each line: a code and its gist. */
    static final String[] CODE = {"CONTEST", "THREAT +", "WAVE 2", "WAVE 3", "WAVE 4", "WAVE 5", "SITE LOST", "SITE TAKEN", "AIR", "HELO", "STRIKE", "NAVAL", "NODE"};
    static final String[] GIST = {"开始争夺据点", "战局烈度升级", "第二波 · 增派兵力", "第三波来袭", "第四波来袭", "第五波 · 最后一波", "争夺失败 · 据点被夺回", "争夺成功 · 据点占领",
            "派遣空中单位", "派遣直升机", "派遣战术单位", "派遣海军单位", "节点内无人防守"};

    static {
        java.util.Arrays.fill(LAST, -999);
    }

    private ContestVoice() {}

    /** Queue a line; a dispatch line only when the backlog is short and that kind was not said lately. */
    public static void say(int kind) {
        double now = ContestHud.now();
        if (dispatch(kind)) {
            if (now - LAST[kind] < DISPATCH_GAP || backlog(now) > DISPATCH_BACKLOG) return;
            LAST[kind] = now;
        }
        QUEUE.add(new int[]{kind});
    }

    static boolean dispatch(int kind) { return kind >= AIR && kind <= NAVAL; }

    /** Seconds until everything queued has been said. */
    private static double backlog(double now) {
        double t = Math.max(0, busyUntil - now);
        for (int[] q : QUEUE) t += LENGTH[q[0]] + GAP;
        return t;
    }

    /** Client tick (ContestHud.tick): start the next line once the last has finished. */
    static void tick() {
        if (QUEUE.isEmpty()) return;
        double now = ContestHud.now();
        if (now < busyUntil) return;
        int kind = QUEUE.remove(0)[0];
        SoundEvent ev = event(kind);
        Minecraft mc = Minecraft.getInstance();
        if (ev != null && mc.player != null) {
            mc.getSoundManager().play(new SimpleSoundInstance(ev.getLocation(), SoundSource.VOICE, 1f, 1f, RandomSource.create(), false, 0,
                    SoundInstance.Attenuation.NONE, 0, 0, 0, true));
        }
        busyUntil = now + LENGTH[kind] + GAP;
        speaking = kind;
        speakAt = now;
        speakLen = LENGTH[kind];
    }

    /** The intercept panel is up while a line plays and for a short tail after it. */
    static boolean showing(double now) { return speaking >= 0 && now < speakAt + speakLen + .6; }

    public static void clear() {
        QUEUE.clear();
        busyUntil = -99;
        speaking = -1;
    }

    private static SoundEvent event(int kind) {
        return switch (kind) {
            case OPEN -> ModSounds.CONTEST_OPEN.get();
            case LEVEL_UP -> ModSounds.CONTEST_LEVEL_UP.get();
            case WAVE2 -> ModSounds.CONTEST_WAVE2.get();
            case WAVE3 -> ModSounds.CONTEST_WAVE3.get();
            case WAVE4 -> ModSounds.CONTEST_WAVE4.get();
            case WAVE5 -> ModSounds.CONTEST_WAVE5.get();
            case LOST -> ModSounds.CONTEST_LOST.get();
            case WON -> ModSounds.CONTEST_WON.get();
            case AIR -> ModSounds.CONTEST_DISPATCH_AIR.get();
            case HELI -> ModSounds.CONTEST_DISPATCH_HELI.get();
            case TACTICAL -> ModSounds.CONTEST_DISPATCH_TACTICAL.get();
            case NAVAL -> ModSounds.CONTEST_DISPATCH_NAVAL.get();
            case NODE_EMPTY -> ModSounds.CONTEST_NODE_EMPTY.get();
            default -> null;
        };
    }
}

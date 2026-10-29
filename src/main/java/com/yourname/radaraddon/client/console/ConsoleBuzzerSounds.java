package com.yourname.radaraddon.client.console;

import com.yourname.radaraddon.client.display.SensorDisplayRenderer;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/**
 * 蜂鸣器部件发声（PL-008 A4，客户端）：面板 BER 画到"通电且 on"的蜂鸣器就 {@link #note} 一下，
 * 客户端 tick 按音色节奏在面板位置放原版音符音（船上按 {@link SensorDisplayRenderer#blockWorldCenter} 换世界坐标）；
 * 0.5 s 没再被画到（看不见 / 关了 / 拆了）就停。只是提示音，不走网络。
 */
public final class ConsoleBuzzerSounds {

    private record Key(BlockPos panel, int cell) {}

    private static final Map<Key, long[]> ACTIVE = new HashMap<>();
    /** 音色节奏（tick）：0 嘀 / 1 急促 / 2 低鸣 */
    private static final int[] PERIOD = {12, 4, 20};
    private static final float[] PITCH = {1.6f, 2.0f, 0.7f};
    private static final double MAX_DIST_SQ = 24.0 * 24.0;

    private ConsoleBuzzerSounds() {}

    static void note(BlockPos panel, int cell, int tone) {
        long now = System.currentTimeMillis();
        long[] st = ACTIVE.computeIfAbsent(new Key(panel.immutable(), cell), k -> new long[]{0, 0, 0});
        st[0] = now;
        st[2] = Math.max(0, Math.min(2, tone));
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            ACTIVE.clear();
            return;
        }
        long now = System.currentTimeMillis(), gt = mc.level.getGameTime();
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        for (Iterator<Map.Entry<Key, long[]>> it = ACTIVE.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Key, long[]> e = it.next();
            long[] st = e.getValue();
            if (now - st[0] > 500L) {
                it.remove();
                continue;
            }
            int tone = (int) st[2];
            if (gt - st[1] < PERIOD[tone]) continue;
            st[1] = gt;
            Vec3 at = SensorDisplayRenderer.blockWorldCenter(mc.level, e.getKey().panel());
            if (at.distanceToSqr(cam) > MAX_DIST_SQ) continue;
            mc.getSoundManager().play(new SimpleSoundInstance(SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.BLOCKS,
                    0.6f, PITCH[tone], net.minecraft.util.RandomSource.create(), at.x, at.y, at.z));
        }
    }

    public static void clear() {
        ACTIVE.clear();
    }
}

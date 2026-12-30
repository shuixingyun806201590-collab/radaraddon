package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.carrier.CarrierGhostPlane;
import com.yourname.radaraddon.carrier.CarrierPlaneState;
import com.yourname.radaraddon.init.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * 幽灵机引擎音：radaraddon engine_start（起飞）+ engine_loop（空中循环）。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CarrierGhostEngineSounds {

    /** planeKey → 上一帧是否空中 */
    private static final Map<Long, Boolean> WAS_AIR = new HashMap<>();
    /** 循环音冷却（tick） */
    private static final Map<Long, Integer> LOOP_CD = new HashMap<>();

    private CarrierGhostEngineSounds() {}

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.isPaused()) return;
        if (CarrierClientGhosts.count() == 0) {
            WAS_AIR.clear();
            LOOP_CD.clear();
            return;
        }

        SoundEvent startEv = ModSounds.ENGINE_START.get();
        SoundEvent loopEv = ModSounds.ENGINE_LOOP.get();
        if (startEv == null && loopEv == null) return;

        Vec3 cam = mc.player.position();
        Set<Long> seen = new HashSet<>();
        RandomSource rand = mc.level.random;

        for (CarrierGhostPlane g : CarrierClientGhosts.sample(mc.getFrameTime())) {
            if (Double.isNaN(g.x)) continue;
            long key = g.compositeKey();
            seen.add(key);
            CarrierPlaneState st = CarrierPlaneState.byId(g.state);
            boolean air = st != CarrierPlaneState.DECK;
            boolean was = WAS_AIR.getOrDefault(key, false);

            double dx = g.x - cam.x;
            double dy = g.y - cam.y;
            double dz = g.z - cam.z;
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (dist > 96.0) {
                WAS_AIR.put(key, air);
                continue;
            }

            float vol = (float) Mth.clamp(1.15 - dist / 90.0, 0.08, 1.0);

            if (air && !was && startEv != null) {
                play(startEv, g.x, g.y, g.z, vol * 0.85f, 0.95f + rand.nextFloat() * 0.1f);
                LOOP_CD.put(key, 8);
            }

            if (air && loopEv != null && Math.abs(g.engineRot) > 0.05f) {
                int cd = LOOP_CD.getOrDefault(key, 0);
                if (cd <= 0) {
                    float gain = vol * RotorSoundMix.ENGINE_LOOP * HitSfxClientConfig.rotorVolume();
                    if (gain > 0) play(loopEv, g.x, g.y, g.z, gain, 0.9f + rand.nextFloat() * 0.2f);
                    LOOP_CD.put(key, 12 + rand.nextInt(6));
                } else {
                    LOOP_CD.put(key, cd - 1);
                }
            }

            WAS_AIR.put(key, air);
        }

        WAS_AIR.keySet().removeIf(k -> !seen.contains(k));
        LOOP_CD.keySet().removeIf(k -> !seen.contains(k));
    }

    private static void play(SoundEvent ev, double x, double y, double z, float vol, float pitch) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        mc.level.playLocalSound(x, y, z, ev, net.minecraft.sounds.SoundSource.NEUTRAL, vol, pitch, false);
    }
}

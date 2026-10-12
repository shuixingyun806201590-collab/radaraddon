package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 客户端后坐力处理 —— 屏幕震颤 + 耳鸣效果。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class ClientRecoilHandler {

    private static float screenShakeIntensity = 0;
    private static int screenShakeTicks = 0;
    private static int tinnitusTicks = 0;

    public static void triggerScreenShake(float intensity, int duration) {
        screenShakeIntensity = Math.max(screenShakeIntensity, intensity);
        screenShakeTicks = Math.max(screenShakeTicks, duration);
    }

    public static void triggerTinnitus(int duration) {
        tinnitusTicks = Math.max(tinnitusTicks, duration);
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;

        // 屏幕震颤衰减
        if (screenShakeTicks > 0) {
            screenShakeTicks--;
        }
        if (screenShakeIntensity > 0.01f) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                float shake = screenShakeIntensity * 0.3f;
                float yaw = (float) (Math.random() - 0.5) * shake;
                float pitch = (float) (Math.random() - 0.5) * shake;
                mc.player.setYRot(mc.player.getYRot() + yaw);
                mc.player.setXRot(mc.player.getXRot() + pitch);
            }
            screenShakeIntensity *= 0.85f;
        } else {
            screenShakeIntensity = 0;
        }

        // 耳鸣效果
        if (tinnitusTicks > 0) {
            tinnitusTicks--;
            if (tinnitusTicks % 4 == 0) {
                playTinnitusSound();
            }
        }
    }

    private static void playTinnitusSound() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        mc.getSoundManager().play(
            new SimpleSoundInstance(
                SoundEvents.AMBIENT_CAVE.value(),
                SoundSource.AMBIENT,
                0.5f,
                0.5f,
                net.minecraft.util.RandomSource.create(),
                mc.player.getX(),
                mc.player.getY(),
                mc.player.getZ()
            )
        );
    }
}

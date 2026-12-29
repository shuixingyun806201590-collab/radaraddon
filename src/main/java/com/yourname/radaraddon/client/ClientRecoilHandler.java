package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.cannon.CannonShake;
import com.yourname.radaraddon.testflight.craft.client.CraftClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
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
    private static ClientLevel quakeLevel;
    private static long quakeStart;
    private static int quakeTicks;
    private static float quake;
    private static final CannonShake CANNON = new CannonShake();
    private static ClientLevel cannonLevel;

    // The existing cannon FX packet supplies a world location and arrival time. Unlike
    // traditional recoil this must never steer the player, an optic or a flight control.
    public static void cannonPulse(ClientLevel level, int delay, int ticks, double intensity) {
        if (level == null || !(intensity > 0) || !Double.isFinite(intensity)) return;
        if (cannonLevel != level) {
            CANNON.clear();
            cannonLevel = level;
        }
        CANNON.push(level.getGameTime() + delay, ticks, intensity);
    }

    /** Also called immediately after the pilot camera writes its final view angles. */
    public static void applyCannonShake(ViewportEvent.ComputeCameraAngles event) {
        if (cannonLevel == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != cannonLevel || event.getCamera() != mc.gameRenderer.getMainCamera()
                || ParticleWaterDepth.skipFrame() || ShaderPipelineCompat.shadowPass()) return;
        double now = cannonLevel.getGameTime() + event.getPartialTick();
        double amplitude = CANNON.sample(now) * mc.options.damageTiltStrength().get();
        if (amplitude <= 0) return;
        event.setPitch(event.getPitch() - (float)amplitude);
        event.setRoll(event.getRoll() + (float)CannonShake.roll(now, amplitude));
    }

    public static void triggerScreenShake(float intensity, int duration) {
        if (duration < 0) {
            // A ground pulse moves the rendered camera only. Keep the original
            // positive-duration behaviour for gun recoil and other existing sources.
            ClientLevel level=Minecraft.getInstance().level;
            if (level==null || duration < -40 || !Float.isFinite(intensity) || intensity<=0) return;
            long now=level.getGameTime();
            if (quakeLevel!=level || intensity>=remaining(now-quakeStart)) {
                quakeLevel=level;
                quakeStart=now;
                quakeTicks=-duration;
                quake=Math.min(5,intensity);
            }
            return;
        }
        screenShakeIntensity = Math.max(screenShakeIntensity, intensity);
        screenShakeTicks = Math.max(screenShakeTicks, duration);
    }

    private static double remaining(double age) {
        if (age<0 || age>=quakeTicks) return 0;
        double envelope=1-age/quakeTicks;
        return quake*envelope*envelope;
    }

    @SubscribeEvent
    public static void groundPulse(ViewportEvent.ComputeCameraAngles event) {
        if (cannonLevel != null && !CraftClient.ownsView()) applyCannonShake(event);
        if (quakeLevel==null) return;
        Minecraft mc=Minecraft.getInstance();
        if (mc.level!=quakeLevel || ParticleWaterDepth.skipFrame() || ShaderPipelineCompat.shadowPass()) return;
        double age=quakeLevel.getGameTime()-quakeStart+event.getPartialTick();
        double strength=remaining(age)*mc.options.damageTiltStrength().get();
        double rate=quakeTicks<=3 ? 2.7 : .74+Math.min(1,quake*.25)*1.12;
        event.setPitch(event.getPitch()+(float)(strength*Math.sin(age*rate)));
        event.setRoll(event.getRoll()+(float)(.18*strength*Math.sin(age*rate*1.26)));
    }

    public static void triggerTinnitus(int duration) {
        tinnitusTicks = Math.max(tinnitusTicks, duration);
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (cannonLevel != null && (Minecraft.getInstance().level != cannonLevel
                || CANNON.expired(cannonLevel.getGameTime()))) {
            cannonLevel = null;
            CANNON.clear();
        }
        if (quakeLevel!=null && (Minecraft.getInstance().level!=quakeLevel
                || remaining(quakeLevel.getGameTime()-quakeStart)<=0)) quakeLevel=null;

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

package com.yourname.radaraddon.client.radio;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.Locale;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** 仅客户端本地通联。两类电台取各自最近点，每组轮换一次语音通道。 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class RadioBlockAmbientAudio {
    private static final SoundEvent[] CLIPS = new SoundEvent[RadioAmbientProgram.CLIPS];
    static {
        for (int i = 0; i < CLIPS.length; i++) {
            String id = String.format(Locale.ROOT, "radio_ambient.contact_%02d", i + 1);
            CLIPS[i] = SoundEvent.createVariableRangeEvent(new ResourceLocation(RadarAddonMod.MOD_ID, id));
        }
    }

    private static final int OPEN = 0, SPEECH = 1, CLOSE = 2;
    private static final RadioAmbientSources SOURCES = new RadioAmbientSources();
    private static ClientLevel level;
    // 播放进度只含下标，切换维度时无需从第一句重新开始。
    private static final RadioAmbientProgram PROGRAM = new RadioAmbientProgram(new Random());
    private static RadioAmbientSound current;
    private static int quiet, scanDelay, phase, age;
    private static boolean hall, preferHall;

    private RadioBlockAmbientAudio() {}

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear(Minecraft.getInstance());
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        if (mc.level != level || mc.player == null) {
            if (level != null) clear(mc);
            if (mc.player == null || !VsPhysics.isLiveLevel(mc.level)) return;
            level = mc.level;
        }
        if (level == null || mc.isPaused() || !mc.gameRenderer.getMainCamera().isInitialized()) return;
        if (quiet > 0 && --quiet > 0) return;
        if (--scanDelay <= 0) {
            scanDelay = 10;
            SOURCES.scan(level, mc.gameRenderer.getMainCamera().getPosition());
            if (current != null && !current.selected(SOURCES)) {
                finish(mc);
                return;
            }
        }
        if (current == null) {
            if (!SOURCES.found(false) && !SOURCES.found(true)) return;
            hall = SOURCES.found(true) && (preferHall || !SOURCES.found(false));
            preferHall = hall;
            if (PROGRAM.startsExchange()) play(mc, OPEN, ModSounds.RADIO_PTT_ON.get());
            else play(mc, SPEECH, CLIPS[PROGRAM.current()]);
            return;
        }
        if (current.interrupted) {
            finish(mc);
            return;
        }
        // 按键音约四分之一秒。通联本身由流式音轨自然播完，保留原带里的收发与换气。
        if (mc.getSoundManager().isActive(current) && (phase == SPEECH || ++age < 7)) return;
        if (phase == OPEN) {
            mc.getSoundManager().stop(current);
            play(mc, SPEECH, CLIPS[PROGRAM.current()]);
        } else if (phase == SPEECH) {
            PROGRAM.advance();
            if (PROGRAM.atBoundary()) preferHall = !hall;
            if (PROGRAM.startsExchange()) play(mc, CLOSE, ModSounds.RADIO_PTT_OFF.get());
            else finish(mc);
        } else {
            finish(mc);
        }
    }

    private static void play(Minecraft mc, int next, SoundEvent sound) {
        phase = next;
        age = 0;
        current = new RadioAmbientSound(level, SOURCES, hall, phase != SPEECH, sound);
        if (!current.isStopped()) mc.getSoundManager().play(current);
    }

    private static void finish(Minecraft mc) {
        if (current != null) mc.getSoundManager().stop(current);
        current = null;
        scanDelay = 0;
        quiet = PROGRAM.pauseTicks();
    }

    private static void clear(Minecraft mc) {
        if (current != null) mc.getSoundManager().stop(current);
        current = null;
        level = null;
        quiet = scanDelay = 0;
        preferHall = false;
    }
}

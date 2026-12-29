package com.yourname.radaraddon.audio;

import com.yourname.radaraddon.client.BombWhistleOutput;
import com.yourname.radaraddon.client.HitSfxClientConfig;
import java.util.IdentityHashMap;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static com.yourname.radaraddon.audio.RadarPcmMixer.*;

/** SoundInstance objects never cross the client thread boundary. */
@Mod.EventBusSubscriber(modid="radaraddon", value=Dist.CLIENT)
public final class RadarAudioClient {
    private static final IdentityHashMap<SoundInstance, Handle> playing = new IdentityHashMap<>();
    private static ClientLevel world;
    private static boolean enabled = true;

    private RadarAudioClient() {}

    public static boolean owns(SoundInstance sound) {
        return sound != null && sound.getLocation() != null && "radaraddon".equals(sound.getLocation().getNamespace())
                && HitSfxClientConfig.independentAudio();
    }

    private static Group group(SoundInstance s, String name) {
        if (s.getSource() == SoundSource.MASTER || name.startsWith("rwr_") || name.contains("siren")
                || name.contains("alarm") || name.contains("alert") || name.contains("warn")
                || name.startsWith("ui.") || name.equals("sonar_ping")) return Group.ALERT;
        return s.isLooping() || s instanceof FrameSound || s instanceof com.yourname.radaraddon.client.RackFlightSound ? Group.LOOP : Group.COMBAT;
    }

    private static float rawGain(SoundInstance s) {
        return s instanceof AbstractSoundInstance a ? a.volume : s.getVolume();
    }

    private static Pose pose(Minecraft mc, Camera camera, SoundInstance s, Handle handle) {
        double gain = rawGain(s);
        double pitch = s instanceof AbstractSoundInstance a ? a.pitch : s.getPitch();
        double x = s.getX(), y = s.getY(), z = s.getZ();
        if (!Double.isFinite(gain) || !Double.isFinite(pitch) || !Double.isFinite(x)
                || !Double.isFinite(y) || !Double.isFinite(z)) return null;
        gain = Math.min(1, gain * (s.getSource() == SoundSource.MASTER ? 1 : mc.options.getSoundSourceVolume(s.getSource())))
                * mc.options.getSoundSourceVolume(SoundSource.MASTER);
        if (s.isRelative()) return Pose.spatial(handle, x, y, z, 1, 0, 0, gain, pitch);
        var eye = camera.getPosition();
        var left = camera.getLeftVector();
        return Pose.spatial(handle, x-eye.x, y-eye.y, z-eye.z, -left.x(), -left.y(), -left.z(), gain, pitch);
    }

    /** True means consumed, including muted, invalid and budget-rejected radaraddon sounds. */
    public static boolean play(SoundInstance s, int delayTicks, boolean flyby) {
        return playFrames(s, delayTicks*(RATE/20L), flyby);
    }

    public static boolean playFrames(SoundInstance s, long frames, boolean flyby) {
        if (!owns(s)) return false;
        Minecraft mc = Minecraft.getInstance();
        if (!mc.isSameThread()) {
            long generation = IndependentAudioOutput.get().generation();
            mc.execute(() -> {
                if (IndependentAudioOutput.get().generation() == generation) playFrames(s, frames, flyby);
            });
            return true;
        }
        sync(mc);
        if (s instanceof FrameSound moving) moving.sampleFrame(mc.getFrameTime());
        if (!s.canPlaySound() || s instanceof TickableSoundInstance t && t.isStopped()) return true;
        String name = s.getLocation().getPath();
        Group group = group(s, name);
        if (playing.size() >= (group == Group.ALERT ? 1536 : 1408)) { retire(s,null); return true; }
        Pose initial = pose(mc, mc.gameRenderer.getMainCamera(), s, null);
        if (initial == null || !initial.valid()) { retire(s,null); return true; }
        if (initial.gain() == 0 && !s.isLooping() && !s.canStartSilent()) return true;
        double scale = s.getAttenuation() == SoundInstance.Attenuation.NONE ? 0 : Math.max(1, rawGain(s));
        Handle h = new Handle(group, s.isLooping(), flyby && group != Group.LOOP && !s.isLooping(), s.getDelay(), initial);
        BattleAcoustics.route(h,name,group,initial.distance(),s.isRelative(),flyby);
        space(mc.gameRenderer.getMainCamera(),s,h);
        Handle old = playing.put(s, h);
        if (old != null) old.stop();
        IndependentAudioOutput.get().playFrames(h, name, false, scale, frames);
        return true;
    }

    public static boolean active(SoundInstance sound) {
        Handle h = playing.get(sound);
        return h != null && h.active() && (!(sound instanceof TickableSoundInstance t) || !t.isStopped());
    }

    private static void retire(SoundInstance s, Handle h) {
        if (h != null) h.stop();
        if (s instanceof AbstractTickableSoundInstance t) t.stop();
    }

    public static void stop(SoundInstance sound) { retire(sound, playing.remove(sound)); }

    public static void stopMatching(ResourceLocation id, SoundSource category) {
        if (id != null && !"radaraddon".equals(id.getNamespace())) return;
        playing.entrySet().removeIf(e -> {
            SoundInstance s = e.getKey();
            if ((id != null && !id.equals(s.getLocation())) || (category != null && category != s.getSource())) return false;
            retire(s, e.getValue());
            return true;
        });
    }

    private static void retireAll() {
        playing.forEach(RadarAudioClient::retire);
        playing.clear();
        BombWhistleOutput.clear();
        BattleAcoustics.clear();
    }

    public static void clear() {
        retireAll();
        IndependentAudioOutput.get().clear();
    }
    static void reload(RadarAudioResources resources) {
        retireAll();
        IndependentAudioOutput.get().reload(resources);
    }

    private static void sync(Minecraft mc) {
        boolean now = HitSfxClientConfig.independentAudio();
        if (world != mc.level || enabled != now) {
            clear();
            world = mc.level;
            enabled = now;
        }
        IndependentAudioOutput.get().pause(mc.isPaused());
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e) {
        clear();
        world = null;
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        sync(mc);
        if (mc.isPaused()) return;
        if (enabled && mc.level != null) BattleAcoustics.update(mc);
        for (var it = playing.keySet().iterator(); it.hasNext();) {
            SoundInstance s = it.next();
            Handle h = playing.get(s);
            if (h.active() && s instanceof TickableSoundInstance t && !t.isStopped()) t.tick();
            if (!h.active() || !s.canPlaySound() || s instanceof TickableSoundInstance t && t.isStopped()) {
                retire(s, h);
                it.remove();
            } else if (mc.level == null) pose(mc, mc.gameRenderer.getMainCamera(), s, h);
        }
    }

    private static void space(Camera camera, SoundInstance s, Handle h) {
        double rear=0;
        if (!s.isRelative()) {
            var eye=camera.getPosition();
            var front=camera.getLookVector();
            double dx=s.getX()-eye.x,dy=s.getY()-eye.y,dz=s.getZ()-eye.z;
            double dot=dx*front.x()+dy*front.y()+dz*front.z();
            if (dot<0) rear=Math.min(1,-dot/Math.sqrt(Math.max(1,dx*dx+dy*dy+dz*dz)));
        }
        h.acoustics(BattleAcoustics.cutoff(h.group,s.isRelative(),s.getLocation().getPath()),rear);
    }

    // RackFlightSound updates its camera-local vector at NORMAL on this same stage.
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void frame(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || playing.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.isPaused() || world != mc.level) return;
        for (SoundInstance s : playing.keySet()) {
            Handle h = playing.get(s);
            if (!h.active()) continue;
            if (s instanceof FrameSound moving) moving.sampleFrame(e.getPartialTick());
            if (s instanceof TickableSoundInstance t && t.isStopped()) h.stop();
            else {
                pose(mc, e.getCamera(), s, h);
                space(e.getCamera(),s,h);
            }
        }
    }
}

package com.yourname.radaraddon.client;

import com.yourname.radaraddon.audio.RadarAudioClient;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import com.yourname.radaraddon.network.RackFlightSoundPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Camera;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** The launch recording includes the fly-away tail. Keep its playback cursor across native/echo handoffs. */
@Mod.EventBusSubscriber(modid="radaraddon", value=Dist.CLIENT)
public final class RackFlightSound extends AbstractTickableSoundInstance {
    private static final Map<UUID, RackFlightSound> SOUNDS = new LinkedHashMap<>();
    static void finish(UUID id) {
        var sound = SOUNDS.remove(id);
        if (sound != null) sound.stop();
    }
    private final ClientLevel level;
    private final RackFlightSoundPacket shot;
    private Vec3 lastPosition;
    private long lastSeen, started = -1;
    private Vec3 lastVelocity;
    private boolean passed;

    private RackFlightSound(ClientLevel level, RackFlightSoundPacket shot) {
        super(MianbaosModernwarfareModSounds.MISSILE_LAUNCHER.get(), SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
        this.level = level;
        this.shot = shot;
        lastPosition = shot.position();
        lastVelocity = shot.velocity();
        volume = 5;
        pitch = 1.0f;
        relative = true;
        lastSeen = level.getGameTime();
    }

    public static void play(RackFlightSoundPacket shot) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || SOUNDS.containsKey(shot.id()) || MunitionDisplay.finished(shot.id())) return;
        if (SOUNDS.size() >= 128) {
            var it = SOUNDS.values().iterator();
            it.next().stop();
            it.remove();
        }
        SOUNDS.put(shot.id(), new RackFlightSound(mc.level, shot));
    }

    @Override public void tick() {
        if (Minecraft.getInstance().level != level) stop();
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        SOUNDS.values().forEach(RackFlightSound::stop);
        SOUNDS.clear();
    }

    @SubscribeEvent public static void frame(RenderLevelStageEvent event) {
        if (SOUNDS.isEmpty() || event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        var mc = Minecraft.getInstance();
        boolean independent = HitSfxClientConfig.independentAudio();
        for (var it = SOUNDS.values().iterator(); it.hasNext();) {
            var sound = it.next();
            if (mc.level != sound.level || sound.isStopped()) { sound.stop(); it.remove(); continue; }
            long now = sound.level.getGameTime();
            if (sound.started >= 0 && now - sound.started > 5 && !(independent ? RadarAudioClient.active(sound) : mc.getSoundManager().isActive(sound))) {
                it.remove();
                continue;
            }
            sound.locate(event.getCamera(), event.getPartialTick(), now);
            if (sound.isStopped()) { it.remove(); continue; }
            if (sound.started < 0) {
                sound.started = now;
                com.yourname.radaraddon.audio.BattleAcoustics.missile(sound.shot.position(),false);
                if (!RadarAudioClient.play(sound, 0, false)) mc.getSoundManager().play(sound);
            }
        }
    }

    private void locate(Camera camera, float partial, long now) {
        var entity = level.getEntity(shot.entityId());
        Vec3 position = null;
        if (entity != null && !entity.isRemoved() && entity.getUUID().equals(shot.id())) {
            position = MunitionSmoothing.modelPosition(entity, partial);
            lastVelocity = entity.getDeltaMovement();
        } else {
            position = MunitionDisplay.soundPosition(shot.id(), partial);
            if (position == null) position = WeaponEchoDisplay.soundPosition(shot.id(), partial);
        }
        if (position != null) {
            lastPosition = position;
            lastSeen = now;
        } else {
            long missing = now - lastSeen;
            if (missing > 12) { stop(); return; }
            position = lastPosition.add(lastVelocity.scale(Math.min(2, Math.max(0, missing))));
        }
        if (!passed && now-started>2 && started>=0 && position.distanceToSqr(camera.getPosition())<48*48
                && lastVelocity!=null && lastVelocity.lengthSqr()>1
                && camera.getPosition().subtract(position).dot(lastVelocity)>0) {
            passed=true;
            com.yourname.radaraddon.audio.BattleAcoustics.missile(position,true);
        }
        // VS updates its render transform after the audio tick. Sample the displayed model and camera together.
        Vector3f local = position.subtract(camera.getPosition()).toVector3f();
        camera.rotation().transformInverse(local);
        x = local.x; y = local.y; z = local.z;
    }
}

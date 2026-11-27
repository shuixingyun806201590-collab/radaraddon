package com.yourname.radaraddon.client;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import com.yourname.radaraddon.network.RackFlightSoundPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** The launch recording includes the fly-away tail. Keep its playback cursor across native/echo handoffs. */
public final class RackFlightSound extends AbstractTickableSoundInstance {
    private final ClientLevel level;
    private final RackFlightSoundPacket shot;
    private Vec3 lastPosition;
    private int missing;
    private Vec3 lastVelocity;

    private RackFlightSound(ClientLevel level, RackFlightSoundPacket shot) {
        super(MianbaosModernwarfareModSounds.MISSILE_LAUNCHER.get(), SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
        this.level = level;
        this.shot = shot;
        lastPosition = shot.position();
        lastVelocity = shot.velocity();
        volume = 5;
        pitch = 0.8f;
        relative = true;
        locate();
    }

    public static void play(RackFlightSoundPacket shot) {
        var mc = Minecraft.getInstance();
        if (mc.level != null) mc.getSoundManager().play(new RackFlightSound(mc.level, shot));
    }

    @Override public void tick() {
        if (Minecraft.getInstance().level != level) { stop(); return; }
        locate();
    }

    private void locate() {
        var mc = Minecraft.getInstance();
        var camera = mc.gameRenderer.getMainCamera();
        float partial = mc.getFrameTime();
        var entity = level.getEntity(shot.entityId());
        Vec3 position = null;
        if (entity != null && !entity.isRemoved() && entity.getUUID().equals(shot.id())) {
            position = entity.getPosition(partial);
            lastVelocity = entity.getDeltaMovement();
        } else {
            position = MunitionDisplay.soundPosition(shot.id(), partial);
            if (position == null) position = WeaponEchoDisplay.soundPosition(shot.id(), partial);
        }
        if (position != null) {
            lastPosition = position;
            missing = 0;
        } else if (++missing > 12) {
            stop();
            return;
        } else if (missing > 1 && missing <= 3) {
            lastPosition = lastPosition.add(lastVelocity);
        }
        // OpenAL relative sources use listener-local axes. Sample source and camera on the same frame.
        Vector3f local = lastPosition.subtract(camera.getPosition()).toVector3f();
        camera.rotation().transformInverse(local);
        x = local.x; y = local.y; z = local.z;
    }
}

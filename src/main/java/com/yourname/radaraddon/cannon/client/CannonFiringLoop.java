package com.yourname.radaraddon.cannon.client;

import com.yourname.radaraddon.audio.FrameSound;
import com.yourname.radaraddon.vs2.ShipAnchorPoint;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

/** One moving bed per audible zone. An explicit release fades it under the recorded tail. */
final class CannonFiringLoop extends AbstractTickableSoundInstance implements FrameSound {
    private ShipAnchorPoint anchor;
    private float target;
    private int fade;

    CannonFiringLoop(SoundEvent sound, ShipAnchorPoint anchor, boolean cabin, float gain) {
        super(sound, SoundSource.BLOCKS, RandomSource.create());
        looping = true;
        relative = cabin;
        attenuation = Attenuation.NONE;
        volume = .22f * gain;
        update(anchor, gain);
    }

    void update(ShipAnchorPoint point, float gain) {
        anchor = point;
        target = gain;
        sampleFrame(0);
    }

    void release() { fade = 2; }
    void discard() { stop(); }

    @Override public void tick() {
        if (fade > 0) {
            volume *= .38f;
            if (--fade == 0) stop();
        } else {
            volume += .72f * (target - volume);
        }
        sampleFrame(0);
    }

    @Override public void sampleFrame(float partial) {
        if (relative) return;
        x = anchor.wx; y = anchor.wy; z = anchor.wz;
        var level = Minecraft.getInstance().level;
        if (!anchor.onShip() || !VsPhysics.isLiveLevel(level)) return;
        var ship = VsPhysics.loadedShipById(level, anchor.shipId);
        if (ship == null) return;
        var p = VsPhysics.pointToWorld(ship, new net.minecraft.world.phys.Vec3(anchor.lx, anchor.ly, anchor.lz), true);
        if (p != null && Double.isFinite(p.x) && Double.isFinite(p.y) && Double.isFinite(p.z)) {
            x = p.x; y = p.y; z = p.z;
        }
    }
}

package com.yourname.radaraddon.client;

import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.rotor.HeliRotorBlockEntity;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * Rotor loops share one gain per spinning block across all three layers.
 * Hear-distance comes from fixed-range SoundEvents (56 / 40 / 96 blocks).
 * Instance volume is loudness only (0..1) — do not stuff range into volume.
 */
@OnlyIn(Dist.CLIENT)
public class HeliRotorLoopSound extends AbstractTickableSoundInstance implements com.yourname.radaraddon.audio.FrameSound {

    public enum Layer {
        ROTOR(.30f), NEAR(.20f), FAR(.26f);

        final float gain;
        Layer(float gain) { this.gain = gain; }
    }

    static final Layer[] LAYERS = Layer.values();
    final HeliRotorBlockEntity be;
    long sourceShip;
    private final Layer layer;
    private final Vec3 local;
    private final org.joml.Vector3d world = new org.joml.Vector3d();

    public HeliRotorLoopSound(HeliRotorBlockEntity be, Layer layer) {
        // BLOCKS category: players rarely mute it (NEUTRAL maps to "Friendly Creatures")
        super(soundFor(layer), SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
        this.be = be;
        this.layer = layer;
        this.looping = true;
        this.delay = 0;
        this.attenuation = Attenuation.LINEAR;
        this.relative = false;
        BlockPos p = be.getBlockPos();
        local = Vec3.atCenterOf(p);
        this.x = p.getX() + 0.5;
        this.y = p.getY() + 0.5;
        this.z = p.getZ() + 0.5;
        this.volume = 0.01f * HitSfxClientConfig.rotorVolume();
        this.pitch = layer == Layer.NEAR ? 0.52f : 1.0f;
    }

    private static SoundEvent soundFor(Layer layer) {
        return switch (layer) {
            case ROTOR -> ModSounds.HELI_ROTOR.get();
            case NEAR -> ModSounds.HELI_NEAR.get();
            case FAR -> ModSounds.HELI_FAR.get();
        };
    }

    @Override
    public void tick() {
        if (be.isRemoved() || be.getLevel() == null || !be.getLevel().isClientSide) {
            stop();
            return;
        }
        float spin = be.spinRatio();
        if (spin <= 0.001f) {
            stop();
            return;
        }

        if (!HitSfxClientConfig.independentAudio()) sampleFrame(1f);

        float target = layer.gain * Mth.clamp(spin, 0f, 1f) * HeliRotorClientSounds.gain(sourceShip);
        this.volume = Mth.lerp(0.12f, this.volume, target);

        if (layer == Layer.NEAR) {
            this.pitch = 0.48f + 0.40f * spin;
        } else if (layer == Layer.ROTOR) {
            this.pitch = 0.85f + 0.25f * spin;
        } else {
            this.pitch = 0.92f + 0.12f * spin;
        }
    }

    @Override public void sampleFrame(float partial) {
        if (be.isRemoved() || be.getLevel() == null) { stop(); return; }
        BlockPos p = be.getBlockPos();
        var ship = com.yourname.radaraddon.vs2.VsPhysics.clientShipAt(be.getLevel(), p);
        if (ship == null) world.set(local.x, local.y, local.z);
        else if (!com.yourname.radaraddon.vs2.VsPhysics.renderPointToWorld(ship, local, world)) return;
        x = world.x;
        y = world.y;
        z = world.z;
    }

    public void requestStop() {
        stop();
    }

    public BlockPos rotorPos() {
        return be.getBlockPos();
    }

    public Layer layer() {
        return layer;
    }
}

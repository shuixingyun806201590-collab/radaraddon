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
 * Looping heli SFX (WariumVS assets).
 * Hear-distance comes from fixed-range SoundEvents (56 / 40 / 96 blocks).
 * Instance volume is loudness only (0..1) — do not stuff range into volume.
 */
@OnlyIn(Dist.CLIENT)
public class HeliRotorLoopSound extends AbstractTickableSoundInstance {

    public enum Layer { ROTOR, NEAR, FAR }

    private final HeliRotorBlockEntity be;
    private final Layer layer;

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
        this.x = p.getX() + 0.5;
        this.y = p.getY() + 0.5;
        this.z = p.getZ() + 0.5;
        this.volume = 0.01f;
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
        float th = be.getThrottle();
        float spin = be.spinRatio();
        if (th < 0.02f && spin < 0.03f) {
            stop();
            return;
        }

        BlockPos p = be.getBlockPos();
        Vec3 world = Vec3.atCenterOf(p);
        try {
            Object ship = com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipManagingPos(be.getLevel(), p);
            if (ship != null) {
                Vec3 w = com.yourname.radaraddon.vs2.VS2ReflectionHelper.shipyardPosToWorld(
                        ship, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5);
                if (w != null) world = w;
            }
        } catch (Throwable ignored) {}
        this.x = world.x;
        this.y = world.y;
        this.z = world.z;

        // Loudness only (0..1). Range is on the SoundEvent.
        float loud = switch (layer) {
            case ROTOR -> 0.90f;
            case NEAR -> 0.55f;
            case FAR -> 0.75f;
        };
        float target = loud * Mth.clamp(spin, 0.08f, 1f);
        this.volume = Mth.lerp(0.12f, this.volume, target);

        if (layer == Layer.NEAR) {
            this.pitch = 0.48f + 0.40f * spin;
        } else if (layer == Layer.ROTOR) {
            this.pitch = 0.85f + 0.25f * spin;
        } else {
            this.pitch = 0.92f + 0.12f * spin;
        }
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

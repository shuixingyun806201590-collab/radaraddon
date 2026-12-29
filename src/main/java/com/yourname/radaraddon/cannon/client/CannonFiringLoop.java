package com.yourname.radaraddon.cannon.client;

import com.yourname.radaraddon.audio.FrameSound;
import com.yourname.radaraddon.cannon.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

public final class CannonFiringLoop extends AbstractTickableSoundInstance implements FrameSound {
    private final AircraftCannonBlockEntity gun;

    private CannonFiringLoop(AircraftCannonBlockEntity gun) {
        super((gun.profile == AircraftCannonProfile.ROTARY_20 ? AircraftCannonRegistry.ROTARY_LOOP :
                gun.profile == AircraftCannonProfile.HEAVY ? AircraftCannonRegistry.HEAVY_LOOP :
                AircraftCannonRegistry.TWIN_LOOP).get(), SoundSource.BLOCKS, RandomSource.create());
        this.gun = gun;
        looping = true;
        delay = 0;
        volume = .95f;
        pitch = 1;
        sampleFrame(0);
    }

    public static void play(AircraftCannonBlockEntity gun) {
        Minecraft.getInstance().getSoundManager().play(new CannonFiringLoop(gun));
    }

    @Override public void tick() {
        if (gun.isRemoved() || gun.getLevel() != Minecraft.getInstance().level || !gun.loopActive()) stop();
        else sampleFrame(0);
    }

    @Override public void sampleFrame(float partial) {
        var level = gun.getLevel();
        if (level == null || !VsPhysics.isLiveLevel(level) || gun.isRemoved()) return;
        var p = gun.localMuzzle();
        if (VsPhysics.isShipyardBlock(level, gun.getBlockPos()))
            p = VsPhysics.pointToWorld(VsPhysics.shipAt(level, gun.getBlockPos()), p, true);
        if (p != null) { x = p.x; y = p.y; z = p.z; }
    }
}

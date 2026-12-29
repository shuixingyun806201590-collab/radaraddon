package com.yourname.radaraddon.cannon.giant.client;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.cannon.giant.GiantCasingBlockEntity;
import com.yourname.radaraddon.cannon.giant.GiantRegistry;
import com.yourname.radaraddon.cannon.giant.GiantRules;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * ROT-2b rotor loop for one formed gun: volume = rpm / cap, pitch 0.5 + 0.5 * rpm / cap (the loop's bolt clacks are cut for
 * the cap, 4 per second), so spin-up and run-down are heard. Follows the loader centre; on a CBC mount through the
 * contraption entity. Stops when the gun goes (block entity removed / unformed, contraption gone) or after 1 s silent.
 * Top-level class (client).
 */
public class GiantSpinSound extends AbstractTickableSoundInstance implements com.yourname.radaraddon.audio.FrameSound {
    private final GiantCasingBlockEntity be;
    @Nullable
    private final AbstractContraptionEntity host;
    private final Vec3 centre;
    private int quiet;

    GiantSpinSound(GiantCasingBlockEntity be, @Nullable AbstractContraptionEntity host, Vec3 centre) {
        super(GiantRegistry.SND_SPIN.get(), SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
        this.be = be;
        this.host = host;
        this.centre = centre;
        this.looping = true;
        this.delay = 0;
        this.volume = 0.01f;
        place();
        update();
    }

    /** Volume / pitch for an rpm (static so the container test can check the mapping). */
    public static float volumeFor(float rpm) {
        return Math.min(1f, Math.abs(rpm) / GiantRules.ROTOR_MAX_RPM);
    }

    public static float pitchFor(float rpm) {
        return 0.5f + 0.5f * volumeFor(rpm);
    }

    private void place() { sampleFrame(1f); }

    @Override public void sampleFrame(float partial) {
        Vec3 w = host == null ? centre : host.toGlobalVector(centre, partial);
        if (be.getLevel() != null) {
            var ship = com.yourname.radaraddon.vs2.VsPhysics.clientShipAt(be.getLevel(), net.minecraft.core.BlockPos.containing(w));
            if (ship != null) w = com.yourname.radaraddon.vs2.VsPhysics.pointToWorld(ship, w, true);
        }
        if (w == null) return;
        x = w.x;
        y = w.y;
        z = w.z;
    }

    private void update() {
        volume = Math.max(0.001f, volumeFor(be.rpm()));
        pitch = pitchFor(be.rpm());
    }

    @Override
    public void tick() {
        if (be.isRemoved() || !be.isMaster() || be.clientSound != this || (host != null && !host.isAlive())) {
            if (be.clientSound == this) be.clientSound = null;
            stop();
            return;
        }
        place();
        update();
        quiet = Math.abs(be.rpm()) < 0.3f ? quiet + 1 : 0;
        if (quiet > 20) {
            be.clientSound = null;
            stop();
        }
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }
}

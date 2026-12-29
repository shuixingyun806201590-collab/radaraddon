package com.yourname.radaraddon.cannon.giant.client;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.cannon.giant.GiantCasingBlockEntity;
import com.yourname.radaraddon.cannon.giant.GiantRegistry;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * ROT-2b firing loop (War Thunder's GAU-8 burst) while the gun fires: {@link GiantSounds} starts it on the first round of a
 * burst (after the start sample) and ends it when rounds stop; it follows the barrels' front (on a CBC mount through the
 * contraption) and stops itself when it is no longer the gun's current loop. CBC's report marks each actual round on top.
 * Top-level class (client).
 */
public class GiantFireSound extends AbstractTickableSoundInstance implements com.yourname.radaraddon.audio.FrameSound {
    static final float VOLUME = 0.85f;
    private final GiantCasingBlockEntity be;
    @Nullable
    private final AbstractContraptionEntity host;
    private final Vec3 local;

    GiantFireSound(GiantCasingBlockEntity be, @Nullable AbstractContraptionEntity host, Vec3 local, int delayTicks) {
        super(GiantRegistry.SND_FIRE_LOOP.get(), SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
        this.be = be;
        this.host = host;
        this.local = local;
        this.looping = true;
        this.delay = delayTicks;
        this.volume = VOLUME;
        place();
    }

    private void place() { sampleFrame(1f); }

    @Override public void sampleFrame(float partial) {
        Vec3 w = host == null ? local : host.toGlobalVector(local, partial);
        if (be.getLevel() != null) {
            var ship = com.yourname.radaraddon.vs2.VsPhysics.clientShipAt(be.getLevel(), net.minecraft.core.BlockPos.containing(w));
            if (ship != null) w = com.yourname.radaraddon.vs2.VsPhysics.pointToWorld(ship, w, true);
        }
        if (w == null) return;
        x = w.x;
        y = w.y;
        z = w.z;
    }

    @Override
    public void tick() {
        if (be.isRemoved() || be.clientFireSound != this || (host != null && !host.isAlive())) {
            stop();
            return;
        }
        place();
    }
}

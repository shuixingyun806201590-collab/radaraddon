package com.yourname.radaraddon.cannon.giant.client;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.cannon.giant.GiantCasingBlockEntity;
import com.yourname.radaraddon.cannon.giant.GiantCell;
import com.yourname.radaraddon.cannon.giant.GiantFrame;
import com.yourname.radaraddon.cannon.giant.GiantLayout;
import com.yourname.radaraddon.cannon.giant.GiantRegistry;
import com.yourname.radaraddon.cannon.giant.GiantRules;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * ROT-2b client sounds besides the firing report (CBC's big-cannon sound, with the blast wave): the rotor loop
 * ({@link GiantSpinSound}) while the rotor turns, and a clunk at the feeder for each shell fed (a new bit in the synced loaded
 * mask). The dry click is played by the server ({@code GiantHost.dry}). No packets of our own. Top-level class (client tick).
 */
public final class GiantSounds {
    private GiantSounds() {}

    static void tick(Level level, GiantFrame f, GiantCasingBlockEntity be, GiantLayout lay, @Nullable AbstractContraptionEntity host) {
        int mask = be.loadedMask();
        if (be.clientMask >= 0 && (mask & ~be.clientMask) != 0) {
            GiantCell fc = GiantRules.FEED_CELLS[lay.feeder];
            Vec3 p = GiantClientHooks.world(host, f.point(fc.cx(), fc.cy(), fc.z()));
            int n = Integer.bitCount(mask & ~be.clientMask);
            level.playLocalSound(p.x, p.y, p.z, GiantRegistry.SND_FEED.get(), SoundSource.BLOCKS, Math.min(1f, 0.6f + 0.2f * n),
                    0.9f + level.random.nextFloat() * 0.2f, false);
        }
        be.clientMask = mask;
        var sounds = Minecraft.getInstance().getSoundManager();       // restarts if the engine dropped it (out of channels...)
        if (Math.abs(be.rpm()) > 0.5f && !(be.clientSound instanceof GiantSpinSound s && sounds.isActive(s))) {
            GiantSpinSound loop = new GiantSpinSound(be, host, f.point(0, 0, (GiantRules.RL - 1) / 2.0));
            be.clientSound = loop;
            sounds.play(loop);
        }
    }
}

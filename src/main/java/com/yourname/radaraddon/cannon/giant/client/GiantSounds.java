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
 * ROT-2b client sounds besides the per-round report (CBC's big-cannon sound, with the blast wave, kept so the 4-a-second
 * cadence is heard, user 11-17): the rotor loop ({@link GiantSpinSound}) while the rotor turns, with a start when it begins
 * to turn and a stop when it comes to rest; the GAU-8 firing loop ({@link GiantFireSound}) from the first round of a burst
 * (after a start sample) until rounds stop (then an end sample); a clunk at the feeder for each shell fed (a new bit in the
 * synced loaded mask). Rotor / firing audio: War Thunder's GAU-8 (sounds/ATTRIBUTION.txt). The dry click is played by the
 * server ({@code GiantHost.dry}). No packets of our own. Top-level class (client tick).
 */
public final class GiantSounds {
    /** The firing loop starts this many ticks after the start sample (0.24 s long), so the two join. */
    static final int LOOP_DELAY = 4;

    private GiantSounds() {}

    /** Ticks without a round after which a burst counts as over: 1.6 x the round interval at this rpm (at least 6). */
    public static int burstHold(float rpm, int columns) {
        float interval = 1200f / (Math.max(10f, Math.abs(rpm)) * Math.max(1, columns));
        return Math.max(6, Math.round(1.6f * interval));
    }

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
        var sounds = Minecraft.getInstance().getSoundManager();
        long now = level.getGameTime();
        boolean newRound = false;
        for (long[] r : be.recentShots)
            if (r[0] > be.clientLastShot) {
                be.clientLastShot = r[0];
                newRound = true;
            }
        Vec3 front = f.point(0, 0, -Math.max(1, lay.longest()));
        if (newRound && be.clientFireSound == null) {                  // a burst begins
            Vec3 p = GiantClientHooks.world(host, front);
            level.playLocalSound(p.x, p.y, p.z, GiantRegistry.SND_FIRE_START.get(), SoundSource.BLOCKS, 1f, 1f, false);
            GiantFireSound loop = new GiantFireSound(be, host, front, LOOP_DELAY);
            be.clientFireSound = loop;
            sounds.play(loop);
        } else if (be.clientFireSound != null && now - be.clientLastShot > burstHold(be.rpm(), lay.columns.size())) {
            be.clientFireSound = null;                                    // the loop sees it is no longer current and stops
            Vec3 p = GiantClientHooks.world(host, front);
            level.playLocalSound(p.x, p.y, p.z, GiantRegistry.SND_FIRE_END.get(), SoundSource.BLOCKS, 0.9f, 1f, false);
        }
        float r = Math.abs(be.rpm());
        if (!Float.isNaN(be.clientRpm) && (be.clientRpm < 0.5f) != (r < 0.5f)) {
            Vec3 p = GiantClientHooks.world(host, f.point(0, 0, (GiantRules.RL - 1) / 2.0));
            level.playLocalSound(p.x, p.y, p.z, (r >= 0.5f ? GiantRegistry.SND_SPIN_START : GiantRegistry.SND_SPIN_STOP).get(),
                    SoundSource.BLOCKS, 0.7f, 1f, false);
        }
        be.clientRpm = r;
        // rotor loop; restarts if the engine dropped it (out of channels...)
        if (Math.abs(be.rpm()) > 0.5f && !(be.clientSound instanceof GiantSpinSound s && sounds.isActive(s))) {
            GiantSpinSound loop = new GiantSpinSound(be, host, f.point(0, 0, (GiantRules.RL - 1) / 2.0));
            be.clientSound = loop;
            sounds.play(loop);
        }
    }
}

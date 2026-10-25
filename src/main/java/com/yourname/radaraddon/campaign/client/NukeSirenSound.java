package com.yourname.radaraddon.campaign.client;

import com.yourname.radaraddon.init.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * The nuke-intercept siren (CZ-1, user 10-25 "在据点300m附近有好几个音源的那种3D音效效果"): five towers round the stronghold, each a
 * positional sound (linear fall-off over sounds.json's attenuation_distance 1200; the client hears a sound only that far, the event's
 * fixed range is the server's broadcast range: without it the default 16 blocks left the 270-335 m towers silent, user 10-25),
 * at TOWERS' bearing (turned by the site id, so each
 * stronghold has its own layout) and distance, 12 m over the node. Each tower winds up (nuke_siren_start), then loops
 * (nuke_siren_loop); on a win it winds down (nuke_siren_end), on a detonation it is cut off (the blast takes over). The towers start a
 * little apart (start lag) and late by the sound's travel time to the player, at slightly different pitches, so they beat against each
 * other as real sirens do. One instance per tower and segment (NukeSirenTower holds a tower's schedule); the static half is the towers'
 * scheduler (NukeIntercept ticks it).
 * Top-level class.
 */
@OnlyIn(Dist.CLIENT)
public final class NukeSirenSound extends AbstractTickableSoundInstance {
    /** {bearing deg, distance m, start lag s, pitch}: the same table as the preview (docs/ai/previews/campaign-nuke-intercept.html). */
    static final double[][] TOWERS = {{20, 300, 0, 1.00}, {95, 270, .7, .985}, {160, 335, .35, 1.015}, {235, 285, 1.15, .99}, {305, 320, .5, 1.01}};
    static final double MAST = 12, SPEED_OF_SOUND = 343, FADE_IN = .3, FADE_OUT = .25;
    static final float VOLUME = .65f;

    private static NukeSirenTower[] towers = new NukeSirenTower[0];

    final double born;
    private final boolean fadeIn;
    private boolean fading;
    private double fadeFrom;

    private NukeSirenSound(SoundEvent ev, NukeSirenTower t, boolean loop, boolean fadeIn) {
        super(ev, SoundSource.AMBIENT, SoundInstance.createUnseededRandom());   // a warning, not weather: players who mute rain still hear it
        this.x = t.x; this.y = t.y; this.z = t.z;
        this.looping = loop;
        this.delay = 0;
        this.attenuation = Attenuation.LINEAR;
        this.relative = false;
        this.pitch = (float) t.pitch;
        this.fadeIn = fadeIn;
        this.volume = fadeIn ? .01f : VOLUME;
        this.born = ContestHud.now();
    }

    @Override
    public void tick() {
        double now = ContestHud.now();
        if (fading) {
            double k = 1 - (now - fadeFrom) / FADE_OUT;
            if (k <= 0) { super.stop(); return; }
            volume = (float) (VOLUME * k);
            return;
        }
        if (fadeIn) volume = (float) (VOLUME * Math.min(1, Math.max(.01, (now - born) / FADE_IN)));
    }

    private void fadeOut() { if (!fading) { fading = true; fadeFrom = ContestHud.now(); } }

    /* ---------------- the towers ---------------- */

    /** Start the five towers round (cx, cy, cz) for site id; offset s skips into the wind-up (0 from the top). */
    static void start(double cx, double cy, double cz, int site, double offset) {
        stopAll();
        Minecraft mc = Minecraft.getInstance();
        double now = ContestHud.now(), turn = Math.floorMod(site * 47, 360);
        double px = mc.player != null ? mc.player.getX() : cx, py = mc.player != null ? mc.player.getY() : cy, pz = mc.player != null ? mc.player.getZ() : cz;
        towers = new NukeSirenTower[TOWERS.length];
        for (int i = 0; i < TOWERS.length; i++) {
            double[] tw = TOWERS[i];
            double b = Math.toRadians(tw[0] + turn), x = cx + Math.sin(b) * tw[1], z = cz - Math.cos(b) * tw[1], y = cy + MAST;
            double travel = Math.sqrt((x - px) * (x - px) + (y - py) * (y - py) + (z - pz) * (z - pz)) / SPEED_OF_SOUND;
            towers[i] = new NukeSirenTower(x, y, z, tw[3], now + tw[2] + Math.min(5, travel) - offset);
        }
    }

    /** Every tower winds down (a win): each from where it is, its own travel lag kept. */
    static void end() {
        double now = ContestHud.now();
        for (int i = 0; i < towers.length; i++) {
            NukeSirenTower t = towers[i];
            if (t.seg >= 2) continue;
            if (t.seg < 0) { t.seg = 3; continue; }   // never started: stays silent
            t.endAt = now + TOWERS[i][2] * .5;   // their own start lags, halved: they do not all stop as one
        }
    }

    /** Every tower off now (a detonation, the mission gone, logout). */
    static void stopAll() {
        Minecraft mc = Minecraft.getInstance();
        for (NukeSirenTower t : towers) if (t.playing != null) mc.getSoundManager().stop(t.playing);
        towers = new NukeSirenTower[0];
    }

    /** Client tick: start due towers, chain wind-up into the loop, swap to the wind-down when asked. */
    static void schedule() {
        if (towers.length == 0) return;
        Minecraft mc = Minecraft.getInstance();
        double now = ContestHud.now();
        boolean any = false;
        for (NukeSirenTower t : towers) {
            if (t.seg == 3) continue;
            any = true;
            if (t.endAt >= 0 && now >= t.endAt && t.seg != 2) {
                if (t.playing != null) t.playing.fadeOut();
                play(mc, t, 2, ModSounds.NUKE_SIREN_END.get(), false, false);
                continue;
            }
            if (t.seg < 0 && now >= t.startAt) play(mc, t, 0, ModSounds.NUKE_SIREN_START.get(), false, true);
            else if (t.seg == 0 && !mc.getSoundManager().isActive(t.playing) && now - t.playing.born > .5) play(mc, t, 1, ModSounds.NUKE_SIREN_LOOP.get(), true, false);
            else if (t.seg == 2 && !mc.getSoundManager().isActive(t.playing) && now - t.playing.born > .5) t.seg = 3;
        }
        if (!any) towers = new NukeSirenTower[0];
    }

    private static void play(Minecraft mc, NukeSirenTower t, int seg, SoundEvent ev, boolean loop, boolean fadeIn) {
        t.seg = seg;
        t.playing = new NukeSirenSound(ev, t, loop, fadeIn);
        mc.getSoundManager().play(t.playing);
    }
}

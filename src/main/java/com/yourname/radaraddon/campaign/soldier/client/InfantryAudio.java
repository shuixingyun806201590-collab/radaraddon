package com.yourname.radaraddon.campaign.soldier.client;

import com.yourname.radaraddon.audio.RadarAudioClient;
import com.yourname.radaraddon.client.HitSfxClientConfig;
import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.munitions.WeaponSolids;
import com.yourname.radaraddon.network.SiegeFxPacket;
import com.yourname.radaraddon.sfx.hit.HitSfxProbe;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.phys.Vec3;

/** One impact budget and at most one pending response shared by all fronts. */
final class InfantryAudio {
    private static final RandomSource RANDOM = RandomSource.create();
    private static final int ROAR_DELAY = 10;
    private int impacts, roarIn, cooldown, distant;
    private long nextRoarMillis;
    private Vec3 pending;

    void reset() {
        impacts = roarIn = cooldown = distant = 0;
        nextRoarMillis = 0;
        pending = null;
    }

    private static Vec3 eye() {
        return Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
    }

    private static void play(SoundEvent event, Vec3 at, float volume, float pitch) {
        var sound = new SimpleSoundInstance(event, SoundSource.HOSTILE, volume, pitch, RANDOM, at.x, at.y, at.z);
        if (!RadarAudioClient.play(sound, 0, false)) Minecraft.getInstance().getSoundManager().play(sound);
    }

    boolean farShot(SiegeFxPacket p) {
        double distance = eye().distanceTo(p.from());
        if (distance <= 32 || distance >= 512 || distant >= 2) return false;
        // Blend in during the final metres of the original report. The PCM source rolls off to 512.
        float mix = (float)Math.min(1, (distance-32)/17);
        float gain = (p.detail() & SiegeFxPacket.MG) != 0 ? .36f : .31f;
        play(ModSounds.INFANTRY_SHOT_FAR.get(),p.from(),gain*mix,.97f+(p.seed()&15)*.005f);
        distant++;
        return true;
    }

    boolean impact(ClientLevel level, SiegeFxPacket p) {
        boolean body = (p.detail() & SiegeFxPacket.HIT) != 0;
        if (impacts >= 3 || !body && (p.detail() & SiegeFxPacket.WALL) == 0
                || !(eye().distanceToSqr(p.to()) <= 48 * 48) || !HitSfxClientConfig.enabled()) return false;
        float volume = HitSfxClientConfig.volume();
        if (volume <= 0) return false;
        impacts++;
        SoundEvent event = body ? ModSounds.INFANTRY_IMPACT_BODY.get() : surface(level, p);
        play(event, p.to(), .55f * volume, .94f + RANDOM.nextFloat() * .14f);
        return true;
    }

    private static SoundEvent surface(ClientLevel level, SiegeFxPacket p) {
        // Tracer clipping backs the end off the face by .015 m. Probe just inside it.
        Vec3 step = p.to().subtract(p.from()).normalize().scale(.025);
        Vec3 inside = p.to().add(step);
        BlockPos pos = BlockPos.containing(inside);
        var state = level.isLoaded(pos) ? level.getBlockState(pos) : null;
        if (WeaponSolids.passesThrough(state)) {
            // A hull's storage cell is separate from the world cell. Require a real voxel.
            return WorldShipRayClip.clipShips(level, p.to().subtract(step), inside, 0L) != null
                    ? hard() : ModSounds.INFANTRY_IMPACT_DIRT.get();
        }
        SoundType type = state.getSoundType();
        if (state.is(BlockTags.LEAVES) || state.is(BlockTags.FLOWERS) || type == SoundType.VINE
                || type == SoundType.CROP || type == SoundType.WET_GRASS
                || type == SoundType.GRASS && !state.is(BlockTags.DIRT))
            return ModSounds.INFANTRY_IMPACT_FOLIAGE.get();
        if (state.is(BlockTags.DIRT) || state.is(BlockTags.SAND)) return ModSounds.INFANTRY_IMPACT_DIRT.get();
        return switch (HitSfxProbe.material(state)) {
            case WOOD -> ModSounds.INFANTRY_IMPACT_WOOD.get();
            case EARTH, WATER -> ModSounds.INFANTRY_IMPACT_DIRT.get();
            case STEEL, CONCRETE -> hard();
        };
    }

    private static SoundEvent hard() {
        return RANDOM.nextInt(3) == 0 ? ModSounds.INFANTRY_RICOCHET_HARD.get() : ModSounds.INFANTRY_IMPACT_METAL.get();
    }

    void whistle(SiegeFxPacket p) {
        Vec3 at = p.from(), ear = eye();
        double dx = at.x - ear.x, dz = at.z - ear.z;
        boolean near = dx * dx + dz * dz <= 36 * 36;
        play(near ? ModSounds.ASSAULT_WHISTLE.get() : ModSounds.ASSAULT_WHISTLE_FAR.get(),
                at, near ? .51f : .34f, .98f + (p.seed() & 7) * .007f);
        if (pending == null && cooldown <= ROAR_DELAY && ear.distanceToSqr(at) <= 80 * 80) {
            pending = at;
            roarIn = ROAR_DELAY;
        }
    }

    boolean endTick() {
        // Immediate dust and delayed tracers both spend this tick's slots before the reset.
        impacts = distant = 0;
        if (cooldown > 0) cooldown--;
        if (pending == null || --roarIn > 0) return false;
        Vec3 at = pending;
        pending = null;
        long now = Util.getMillis();
        if (now < nextRoarMillis || !(eye().distanceToSqr(at) <= 80 * 80)) return false;
        play(ModSounds.INFANTRY_CHARGE_ROAR.get(), at, .58f, 1f);
        cooldown = 15 * 20;
        nextRoarMillis = now + 15_000;
        return true;
    }
}

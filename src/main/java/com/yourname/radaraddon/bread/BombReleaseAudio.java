package com.yourname.radaraddon.bread;

import com.yourname.radaraddon.bread.entity.GasbombtansheEntity;
import com.yourname.radaraddon.bread.entity.LittlebombEntity;
import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.pbk.PbkBombEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** One mechanical sound at release. Tracking and flight audio never trigger this event. */
public final class BombReleaseAudio {
    private BombReleaseAudio() {}

    private static BombWhistleTier payload(Entity bomb) {
        // These racks release a body without a falling whistle. Children never release from a rack.
        if (bomb instanceof LittlebombEntity || bomb instanceof GasbombtansheEntity
                || bomb instanceof PbkBombEntity dispenser && !dispenser.submunition()) return BombWhistleTier.LIGHT;
        return BombWhistleTier.of(bomb);
    }

    public static boolean supports(Entity bomb) {
        return payload(bomb) != null;
    }

    public static void play(ServerLevel level, Entity bomb) {
        BombWhistleTier tier = payload(bomb);
        if (tier == null) return;
        Vec3 at = bomb.position();
        BlockPos pos = BlockPos.containing(at);
        if (VsPhysics.isShipyardBlock(level, pos)) {
            at = VsPhysics.pointToWorld(VsPhysics.shipAt(level, pos), at, false);
            if (at == null) return;
        }
        var sound = tier.heavyLatch() ? ModSounds.RACK_UNLATCH_HEAVY : ModSounds.RACK_UNLATCH_LIGHT;
        level.playSound(null, at.x, at.y, at.z, sound.get(), SoundSource.BLOCKS, .48f, 1f);
    }
}

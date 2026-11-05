package com.yourname.radaraddon.beampd;

import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.MissileChaseChunkSupport;
import com.yourname.radaraddon.bread.BombFallAudio;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.ecs2.EcsHitReceipts;
import com.yourname.radaraddon.ecs2.EcsShooterKind;
import com.yourname.radaraddon.firecontrol.FireControlShellTrace;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * LZ-1: hits to kill and the kill itself, as CiwsBlockEntity.fireRound (same hit counts, same removal: index, chase chunk,
 * discard; ECS hit receipt so the console's ledger books it). The receipt is kind VLS / interceptor 0: the turret is an ECS
 * anti-missile (VLS-pool) shooter whose "round" cannot be followed. Top-level.
 */
public final class BeamPdKill {
    private BeamPdKill() {}

    /** CombatRangeConfig.CIWS_HITS_* by munition kind (bomb / gun shell / missile), as the CIWS. */
    public static int need(Entity t) {
        if (isBomb(t)) return BeamPdTuning.NEED_BOMB;
        if (FireControlShellTrace.isCiwsCannonShell(t)) return BeamPdTuning.NEED_SHELL;
        return BeamPdTuning.NEED_MISSILE;
    }

    /** CiwsBlockEntity.isBombThreat. */
    static boolean isBomb(Entity e) {
        if (BombFallAudio.isBombClass(e)) return true;
        if (e == null) return false;
        String n = (e.getType().toShortString() + " " + e.getClass().getSimpleName()).toLowerCase();
        return (n.contains("bomb") || n.contains("jdam") || n.contains("highresistance")) && !n.contains("cruise");
    }

    public static void kill(ServerLevel level, BlockPos turret, Entity threat) {
        Vec3 p = threat.position();
        var spark = MianbaosModernwarfareModParticleTypes.SPARK.get();
        if (spark != null) level.sendParticles(spark, p.x, p.y, p.z, 6, 0.3, 0.3, 0.3, 0.08);
        level.sendParticles(ParticleTypes.SMOKE, p.x, p.y, p.z, 4, 0.25, 0.25, 0.25, 0.02);
        level.sendParticles(ParticleTypes.EXPLOSION, p.x, p.y, p.z, 1, 0, 0, 0, 0);
        level.playSound(null, BlockPos.containing(p), net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE, SoundSource.BLOCKS, 2.4f, 1.15f);
        com.yourname.radaraddon.aps.ApsDiagLog.event(level, turret, "FIRE", "BEAM-PD kill tgt=" + threat.getUUID());
        EcsHitReceipts.record(level.dimension().location().toString(), threat.getUUID(), EcsShooterKind.VLS, 0, level.getGameTime());
        ActiveMissileIndex.remove(level, threat.getUUID());
        MissileChaseChunkSupport.notifyDestroyed(level, threat.getId());
        threat.discard();
    }
}

package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.deadlystrike.learn.DsLearnContract;
import com.yourname.radaraddon.deadlystrike.learn.DsLearnGuide;
import com.yourname.radaraddon.deadlystrike.learn.DsLearnRange;
import com.yourname.radaraddon.deadlystrike.learn.DsLearnTrace;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Reads a learn shot stamped on the projectile. It does not change the damage. */
public final class DsLearnHits {
    private DsLearnHits() {}

    /** Exact projectile identity survives its removal while a bounded destruction job finishes. */
    public static void ship(ServerLevel level, java.util.UUID source, long victim, double applied, boolean killed) {
        if (source == null) return;
        ship(level, DsLearnTrace.shot(source), victim, applied, killed);
    }

    public static void ship(ServerLevel level, long shot, long victim, double applied, boolean killed) {
        shipEffect(level, shot, victim, "MASS_FRACTION", applied, killed);
    }

    public static void shipBlocks(ServerLevel level, java.util.UUID source, long victim, double applied) {
        if (source != null) shipEffect(level, DsLearnTrace.shot(source), victim, "BLOCKS", applied, false);
    }

    private static void shipEffect(ServerLevel level, long shot, long victim, String unit, double applied, boolean killed) {
        if (level == null || victim <= 0 || !DsLearnTrace.belongs(level, shot)) return;
        DsLearnContract contract = DsLearnTrace.contract(shot);
        if (contract == null) return;
        boolean friendly = contract.team == victim || IffRegistry.isFriend(level, contract.team, victim)
                || com.yourname.radaraddon.compat.taov.TaovAllyIff.isSameTeamOrAlly(level, contract.team, victim);
        DsLearnTrace.noteEffect(shot, "ship:" + victim, unit, applied, killed, friendly, level.getGameTime());
    }

    public static void living(ServerLevel level, long shot, Entity victim, double applied, boolean killed) {
        if (victim == null || !DsLearnTrace.belongs(level, shot)) return;
        DsLearnContract contract = DsLearnTrace.contract(shot);
        if (contract == null) return;
        long other = victim.getPersistentData().getLong("radaraddon_host_ship");
        boolean friendly = other > 0 && (other == contract.team || IffRegistry.isFriend(level, contract.team, other)
                || com.yourname.radaraddon.compat.taov.TaovAllyIff.isSameTeamOrAlly(level, contract.team, other));
        if (victim instanceof net.minecraft.server.level.ServerPlayer player)
            friendly |= com.yourname.radaraddon.compat.taov.TaovAllyIff.isFriendlyPlayer(level, contract.team, player);
        DsLearnGuide.note(shot, victim.getUUID().toString(), applied, killed, friendly, level.getGameTime());
    }

    public static void stamp(Entity entity, long shot) {
        DsLearnContract contract = shot <= 0L || entity == null ? null : DsLearnTrace.contract(shot);
        if (contract == null) return;
        CompoundTag tag = entity.getPersistentData();
        tag.putLong(DsLearnGuide.SHOT, shot);
        tag.putString(DsLearnGuide.GUIDE, contract.source);
        tag.putLong("radaraddon_learn_target", contract.target);
        tag.putLong("radaraddon_learn_team", contract.team);
        tag.putInt("radaraddon_learn_gen", contract.generation);
        tag.putString("radaraddon_learn_provider", contract.provider);
        if (DsLearnRange.known(contract.range)) tag.putDouble("radaraddon_learn_range", contract.range);
    }

    public static void blast(Entity missile, Entity victim, double applied, boolean killed) {
        if (missile == null || victim == null || missile == victim) return;
        long shot = missile.getPersistentData().getLong(DsLearnGuide.SHOT);
        if (shot <= 0L || !(missile.level() instanceof ServerLevel level)) return;
        long host = missile.getPersistentData().getLong("radaraddon_host_ship");
        long other = victim.getPersistentData().getLong("radaraddon_host_ship");
        boolean friendly = host > 0L && other > 0L && (host == other || IffRegistry.isFriend(level, host, other));
        DsLearnGuide.note(shot, victim.getUUID().toString(), applied, killed, friendly, level.getGameTime());
    }

}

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
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DsLearnHits {
    private DsLearnHits() {}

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

    @SubscribeEvent
    public static void onDamage(LivingDamageEvent event) {
        if (event == null || event.getSource() == null) return;
        blast(event.getSource().getDirectEntity(), event.getEntity(), event.getAmount(), false);
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event == null || event.getSource() == null) return;
        blast(event.getSource().getDirectEntity(), event.getEntity(), Math.max(event.getEntity().getHealth(), 1.0F), true);
    }
}

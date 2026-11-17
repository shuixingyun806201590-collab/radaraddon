package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.FarCoordEntityGuard;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * SOLDIER-2 (user 11-09 "伤害无视护甲，大约 4~5 发打死玩家，机枪 6 发，狙击枪 3 发"): a soldier's round on a player is
 * radaraddon:soldier_shot - a data-pack damage type (data/radaraddon/damage_type/soldier_shot.json, added to the vanilla tags
 * bypasses_armor and bypasses_enchantments) - for SoldierKind.PLAYER_DAMAGE. The hitscan uses it directly; a Musket Mod bullet
 * that a soldier fired at a real player is turned into it here (its own damage type would let armour count, and its damage is
 * scaled by the mod's mob multiplier), so both paths take the same number of rounds. Vanilla hurt immunity stays as it is.
 * Non-players are not touched. Top-level; server thread.
 */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class SoldierDamage {
    public static final ResourceKey<DamageType> SHOT = ResourceKey.create(Registries.DAMAGE_TYPE, new ResourceLocation("radaraddon", "soldier_shot"));
    private static boolean warned;

    private SoldierDamage() {}

    /** The soldier's damage source for a player; the vanilla mob attack if the data pack entry is missing (logged once). */
    public static DamageSource source(ServerLevel l, SoldierBody soldier) {
        var s = soldier.mob();
        var reg = l.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolder(SHOT);
        if (reg.isPresent()) return new DamageSource(reg.get(), s);
        if (!warned) { warned = true; RadarAddonMod.LOGGER.warn("[Siege] damage type {} missing: soldier rounds fall back to mob attack (armour counts)", SHOT.location()); }
        return l.damageSources().mobAttack(s);
    }

    public static boolean isShot(DamageSource d) {
        return d != null && d.is(SHOT);
    }

    /** A Musket Mod bullet fired by a soldier at a real player: the hit becomes soldier_shot with the player table's damage. */
    @SubscribeEvent
    public static void attack(LivingAttackEvent e) {
        if (!(e.getEntity() instanceof Player p) || !(p.level() instanceof ServerLevel l)) return;
        DamageSource d = e.getSource();
        // SOLDIER-4D1: the player table is the campaign's (ENEMY) soldiers' only; the player's own soldiers come with SOLDIER-4D2
        if (isShot(d) || !(d.getEntity() instanceof SoldierBody s) || s.side() != SoldierSide.ENEMY || FarCoordEntityGuard.isForgeFakePlayer(p)) return;
        Entity direct = d.getDirectEntity();
        if (direct == null || !direct.getClass().getName().startsWith("ewewukek.musketmod")) return;
        e.setCanceled(true);
        p.hurt(source(l, s), SoldierKind.PLAYER_DAMAGE[s.kind()]);
    }
}

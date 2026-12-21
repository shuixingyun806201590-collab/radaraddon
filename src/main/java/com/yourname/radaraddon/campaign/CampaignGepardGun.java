package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.init.ModSounds;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;

/**
 * Gepard twin 35 mm (user 10-21: "猎豹几乎没有伤害，直接用 CBC 的机炮"): real CBC autocannon rounds instead of a dice
 * roll. Flak with a proximity fuze at aircraft, AP at everything else; tracers; CBC handles flight, damage and
 * penetration (its server config limits block damage). Fire sound and muzzle flash are this mod's assets. The rounds
 * carry CampaignSource, so CampaignCbcHits never charges a campaign component for them. Top-level class (tick path).
 */
public final class CampaignGepardGun {
    private CampaignGepardGun() {}

    /** Muzzle speed, blocks/tick (CBC steel autocannon with a full barrel run). */
    static final double SPEED = 7.0;
    static final float SPREAD = 0.6f;
    static final ResourceLocation AP = new ResourceLocation("createbigcannons", "ap_autocannon");
    static final ResourceLocation FLAK = new ResourceLocation("createbigcannons", "flak_autocannon");
    static final ResourceLocation PROXIMITY = new ResourceLocation("createbigcannons", "proximity_fuze");

    /** Rounds per tick from the configured rate (gepard_rpm, default 600 a minute = one every 2 ticks). */
    static double perTick(CampaignSavedData d) {
        return Math.max(0.0, d.config.get("gepard_rpm")) / 1200.0;
    }

    /** One round from a barrel muzzle toward the aim. False when CBC cannot make the round. */
    static boolean fire(ServerLevel l, Vec3 muzzle, Vec3 aim, boolean air, double range, long source) {
        Vec3 dir = aim.subtract(muzzle);
        if (dir.lengthSqr() < 1.0e-6) return false;
        EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(air ? FLAK : AP);
        Entity made = type == null ? null : type.create(l);
        if (!(made instanceof AbstractAutocannonProjectile round)) return false;
        round.setPos(muzzle.x, muzzle.y, muzzle.z);
        round.shoot(dir.x, dir.y, dir.z, (float) SPEED, SPREAD);
        round.setLifetime((int) Math.ceil(range / SPEED) + 10);
        call(round, "setTracer", boolean.class, true);
        if (air) {
            Item fuze = ForgeRegistries.ITEMS.getValue(PROXIMITY);
            if (fuze != null) call(round, "setFuze", ItemStack.class, new ItemStack(fuze));
        }
        round.getPersistentData().putLong("CampaignSource", source);
        return l.addFreshEntity(round);
    }

    /**
     * A campaign-side hull: a campaign unit's ship or a TAOV AI that is not a player's hired / friendly one
     * (user 10-21: the Gepard's real rounds hit the campaign's own AI fighters).
     */
    static boolean campaignSide(ServerLevel l, long shipId) {
        if (shipId <= 0L) return false;
        if (CampaignRuntime.unit(l, shipId) != null) return true;
        return com.yourname.radaraddon.munitions.AiCombatMass.isTaovAi(shipId)
                && !com.yourname.radaraddon.compat.taov.TaovAllyIff.isPlayerSideAi(l, shipId);
    }

    /**
     * Hold fire while a campaign-side hull is near the line of fire (past the muzzle, short of the aim plus the
     * proximity-fuze reach): the flak would burst on it and AP rounds go on past a miss.
     */
    public static boolean friendlyInLine(ServerLevel l, Vec3 muzzle, Vec3 aim, long target) {
        return friendlyInLine(l,muzzle,aim,target,false);
    }

    public static boolean friendlyInLine(ServerLevel l, Vec3 muzzle, Vec3 aim, long target, boolean allied) {
        Vec3 d = aim.subtract(muzzle);
        double len = d.length();
        if (len < 1.0e-3) return false;
        Vec3 u = d.scale(1.0 / len);
        for (var s : com.yourname.radaraddon.vs2.VsShipCache.queryAround(l, muzzle, len + LINE_PAST, Double.NEGATIVE_INFINITY)) {
            if (s.id() == target || s.pos() == null) continue;
            Vec3 r = s.pos().subtract(muzzle);
            double along = r.dot(u);
            if (along < 2.0 || along > len + LINE_PAST) continue;
            double radius = .5 * Math.sqrt(s.dx() * s.dx() + s.dy() * s.dy() + s.dz() * s.dz()) + LINE_CLEAR;
            if (r.subtract(u.scale(along)).lengthSqr() >= radius * radius) continue;
            if (!allied) {
                if (FriendlyArmor.frontEnemy(l,s.id()) || campaignSide(l,s.id())) return true;
            } else {
                if (FriendlyArmor.frontAlly(l,s.id()) || FriendlyArmor.campaignToken(l,s.id())!=null
                        || com.yourname.radaraddon.compat.taov.TaovAllyIff.isPlayerSideAi(l,s.id())) return true;
                for(var player:l.players())if(!player.isSpectator() && CampaignIntel.playerShip(player)==s.id())return true;
            }
        }
        return false;
    }

    /** Fire-line clearance: hull half-diagonal plus this; checked this far past the aim point. */
    static final double LINE_CLEAR = 10.0, LINE_PAST = 60.0;

    /** Muzzle flash, smoke and the shot sound (this mod's assets). */
    public static void effects(ServerLevel l, Vec3 m, Vec3 dir) {
        var fire = MianbaosModernwarfareModParticleTypes.MORTARFIRE.get();
        var spark = MianbaosModernwarfareModParticleTypes.SPARK.get();
        var smoke = MianbaosModernwarfareModParticleTypes.AUTOCANNONTRAILSMOKE.get();
        if (fire != null) l.sendParticles(fire, m.x, m.y, m.z, 1, dir.x * .05, dir.y * .05, dir.z * .05, .02);
        if (spark != null) l.sendParticles(spark, m.x, m.y, m.z, 3, .12, .12, .12, .05);
        if (smoke != null) l.sendParticles(smoke, m.x, m.y, m.z, 2, .15, .15, .15, .01);
        l.playSound(null, m.x, m.y, m.z, ModSounds.AUTO_CANNON_FIRE.get(), SoundSource.HOSTILE, 3.0f,
                0.9f + l.random.nextFloat() * 0.2f);
    }

    /** CBC builds differ in which setters they expose; a missing one only costs the tracer or the fuze. */
    private static void call(Object target, String name, Class<?> arg, Object value) {
        try {
            target.getClass().getMethod(name, arg).invoke(target, value);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
        }
    }
}

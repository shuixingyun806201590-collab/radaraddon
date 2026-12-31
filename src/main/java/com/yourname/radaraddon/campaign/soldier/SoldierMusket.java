package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * User 11-06 ("用这个mod的音效和子弹逻辑"): with Musket Mod (ewewukek, MIT, modid {@code musketmod}) installed, a soldier's rifle round
 * is that mod's own bullet entity - flight time, drop, distance falloff, headshots, its fly-by and hit sounds - with its muzzle smoke;
 * the musket shot sound itself is shipped with this mod (radaraddon:musket_fire), mod or not. Soft dependency: nothing of it is shipped or compiled against; looked up by name once, and any miss turns
 * it off for the session (SoldierFire then keeps its own hitscan, SoldierFx, the existing sounds).
 * <p>
 * Only names Musket Mod itself defines are reflected (its constructor, setVelocity, damage, setDropReduction, setPelletCount, Config,
 * MusketMod.sendSmokeEffect); vanilla calls go through the vanilla types so they stay remapped. Its damage for a non-player owner
 * is scaled by Config.mobDamageMultiplier (0.5 by default): the soldier's damage is divided by it so the balance stays
 * SoldierKind.DAMAGE at the muzzle. Friendly rounds never hurt another soldier (SiegeSoldier.friendly / SoldierSide.immune: the owner is a soldier of the side).
 * Server thread. Top-level.
 */
public final class SoldierMusket {
    public static final String ROUND_TYPE = "ewewukek.musketmod.BulletEntity";
    private static boolean tried, ok;
    private static Constructor<?> ctor;
    private static Method setVelocity, setDropReduction, setPelletCount, smoke;
    private static Field damage, speedCfg, mobMulCfg;

    private SoldierMusket() {}

    /** Musket Mod is installed and every piece this needs was found. */
    static boolean on() {
        if (tried) return ok;
        tried = true;
        try {
            if (!ModList.get().isLoaded("musketmod")) return ok = false;
            Class<?> bullet = Class.forName(ROUND_TYPE);
            Class<?> cfg = Class.forName("ewewukek.musketmod.Config");
            Class<?> mod = Class.forName("ewewukek.musketmod.MusketMod");
            ctor = bullet.getConstructor(net.minecraft.world.level.Level.class);
            setVelocity = bullet.getMethod("setVelocity", float.class, Vec3.class);
            setDropReduction = bullet.getMethod("setDropReduction", float.class);
            setPelletCount = bullet.getMethod("setPelletCount", int.class);
            damage = bullet.getField("damage");
            speedCfg = cfg.getField("musketBulletSpeed");
            mobMulCfg = cfg.getField("mobDamageMultiplier");
            smoke = mod.getMethod("sendSmokeEffect", ServerLevel.class, Vec3.class, Vec3.class);
            ok = true;
        } catch (Throwable t) {
            ok = false;
            RadarAddonMod.LOGGER.warn("[Siege] Musket Mod found but not usable for soldiers ({}); soldiers keep their own rounds", t.toString());
        }
        if (ok) RadarAddonMod.LOGGER.info("[Siege] soldiers fire Musket Mod bullets and sounds");
        return ok;
    }

    /**
     * Fires one Musket Mod bullet from {@code from} along {@code dir} (unit, already scattered) carrying {@code dmg} at the muzzle;
     * plays its musket shot and smoke. False when it could not (the caller falls back to its own round).
     */
    static boolean fire(ServerLevel l, SoldierBody soldier, Vec3 from, Vec3 dir, float dmg, float volume, float pitch) {
        var s = soldier.mob();
        if (!on()) return false;
        try {
            Entity b = (Entity) ctor.newInstance(l);
            if (b instanceof Projectile p) p.setOwner(s);
            b.setPos(from.x, from.y, from.z);
            b.setOldPosAndRot();
            setVelocity.invoke(b, speedCfg.getFloat(null), dir);
            float mul = mobMulCfg.getFloat(null);
            damage.setFloat(b, mul > 0.05f ? dmg / mul : dmg);
            setDropReduction.invoke(b, 0f);
            setPelletCount.invoke(b, 1);
            if (soldier.stamp() != 0) b.getPersistentData().putLong("CampaignSource", soldier.stamp());
            if (!l.addFreshEntity(b)) return false;
            l.playSound(null, from.x, from.y, from.z, com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds.MUSKET_FIRE.get(), SoundSource.HOSTILE, volume, pitch);
            smoke.invoke(null, l, from, dir);
            return true;
        } catch (Throwable t) {
            ok = false;   // something changed under us: back to the soldiers' own rounds for this session
            RadarAddonMod.LOGGER.warn("[Siege] Musket Mod bullet failed ({}); soldiers keep their own rounds", t.toString());
            return false;
        }
    }
}

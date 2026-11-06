package com.yourname.radaraddon.campaign;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

import java.lang.reflect.Method;

/**
 * PL-016 S4b (user 11-06 D9: "cbcms是另外一个模组" - the town guns fire CBC More Shells' anti-aircraft rounds, fuzes and bursts
 * left to the mods): one round from a town gun's muzzle. Light guns (autocannon) fire CBC's {@code flak_autocannon} with a
 * proximity fuze exactly as the Gepard does (CBCMS 0.1.0 has no autocannon anti-aircraft round); heavy guns fire CBCMS's
 * {@code antiair_he_shell} (a fuzed big-cannon shell: CBC's proximity fuze is put in its fuze slot), or CBC's
 * {@code shrapnel_shell} with the same fuze when CBCMS is missing or will not make the round. Rounds carry CampaignSource (no
 * campaign component is charged for them). Void-spawned, unlimited (user 11-06 D5). Top-level class (tick path).
 */
public final class CampaignCityFlakShot {
    static final String CBCMS = "cbcmoreshells", CBC = "createbigcannons";
    /** Heavy shell muzzle speed (blocks/tick: four big cartridges) and gravity per tick (antiair_he_shell JSON: -0.04). */
    static final double HEAVY_SPEED = 8.0, HEAVY_G = 0.04, LIGHT_G = 0.025;
    static final float HEAVY_SPREAD = 0.4f;

    private CampaignCityFlakShot() {}

    /** A light round (CBC flak_autocannon, proximity fuze, tracer) toward aim. */
    static boolean light(ServerLevel l, Vec3 muzzle, Vec3 aim, double range, long source) {
        return CampaignGepardGun.fire(l, muzzle, aim, true, range, source);
    }

    /** A heavy round toward aim: CBCMS antiair_he_shell, else CBC shrapnel_shell, proximity-fuzed. */
    static boolean heavy(ServerLevel l, Vec3 muzzle, Vec3 aim, double range, long source) {
        Vec3 dir = aim.subtract(muzzle);
        if (dir.lengthSqr() < 1.0e-6) return false;
        if (ModList.get().isLoaded(CBCMS) && shell(l, CBCMS, "antiair_he_shell", muzzle, dir, range, source)) return true;
        return shell(l, CBC, "shrapnel_shell", muzzle, dir, range, source);
    }

    /** A big-cannon shell made the way its block makes it (getProjectile(level, stack)), fuzed, shot from the muzzle. */
    private static boolean shell(ServerLevel l, String mod, String path, Vec3 muzzle, Vec3 dir, double range, long source) {
        try {
            Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(mod, path));
            if (!(item instanceof BlockItem bi)) return false;
            Method make = find(bi.getBlock().getClass(), "getProjectile", 2);
            if (make == null) return false;
            make.setAccessible(true);
            Object made = make.invoke(bi.getBlock(), l, new ItemStack(item));
            if (!(made instanceof Projectile round)) return false;
            round.setPos(muzzle.x, muzzle.y, muzzle.z);
            round.xo = muzzle.x;
            round.yo = muzzle.y;
            round.zo = muzzle.z;
            round.shoot(dir.x, dir.y, dir.z, (float) HEAVY_SPEED, HEAVY_SPREAD);
            Item fuze = ForgeRegistries.ITEMS.getValue(CampaignGepardGun.PROXIMITY);
            if (fuze != null) call(round, "setFuze", ItemStack.class, new ItemStack(fuze));
            call(round, "setTracer", boolean.class, true);
            call(round, "setLifetime", int.class, (int) Math.ceil(range / HEAVY_SPEED) + 20);
            round.getPersistentData().putLong("CampaignSource", source);
            return l.addFreshEntity(round);
        } catch (Throwable t) {
            return false;
        }
    }

    /** A method of that name and parameter count up the class chain (CBC's projectile blocks declare getProjectile in a parent). */
    private static Method find(Class<?> c, String name, int params) {
        for (; c != null && c != Object.class; c = c.getSuperclass())
            for (Method m : c.getDeclaredMethods()) if (m.getName().equals(name) && m.getParameterCount() == params) return m;
        return null;
    }

    /** Calls a one-argument setter if the round has it (a missing one is not an error: not every shell has a tracer or a lifetime). */
    private static void call(Entity e, String name, Class<?> type, Object arg) {
        for (Class<?> c = e.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Method m = c.getDeclaredMethod(name, type);
                m.setAccessible(true);
                m.invoke(e, arg);
                return;
            } catch (NoSuchMethodException ignored) {
                // try the parent
            } catch (Throwable t) {
                return;
            }
        }
    }

    /**
     * Where to aim at a target at pos moving vel (blocks/tick) for a round of the given speed and gravity: first-order lead (two
     * passes on the flight time) and the drop over that time added back. No knowledge of the target's future turns.
     */
    static Vec3 lead(Vec3 muzzle, Vec3 pos, Vec3 vel, double speed, double g) {
        double t = muzzle.distanceTo(pos) / speed;
        Vec3 at = pos.add(vel.scale(t));
        t = muzzle.distanceTo(at) / speed;
        at = pos.add(vel.scale(t));
        return at.add(0, 0.5 * g * t * t, 0);
    }
}

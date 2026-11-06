package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityFlakAim;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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
 * <p>User 11-06 after testing: the heavy rounds (antiair_he_shell, and the shrapnel_shell fallback) carry CBC's timed fuze
 * ({@code createbigcannons:timed_fuze}, {@code FuzeTimer} = the ticks to the meeting point, CityFlakAim.fuze) instead of the proximity
 * fuze ("把大炮的引信改成定时引信"; the proximity fuze only if CBC has no timed one); the light rounds keep the proximity fuze. Aim
 * and flight time come from CityFlakAim.solve with each round's gravity and drag (lead, drop and drag together).
 */
public final class CampaignCityFlakShot {
    static final String CBCMS = "cbcmoreshells", CBC = "createbigcannons";
    /** Heavy shell muzzle speed (blocks/tick: four big cartridges) and gravity per tick (antiair_he_shell JSON: -0.04). */
    static final double HEAVY_SPEED = 8.0, HEAVY_G = 0.04, LIGHT_G = 0.025;
    /** Drag per tick (antiair_he_shell JSON 0.01, linear; CBC autocannon rounds 0.01, TK-013). */
    static final double HEAVY_DRAG = 0.01, LIGHT_DRAG = 0.01;
    /** Longest flight solved for (ticks): heavy ~560 blocks with drag, light its lifetime (CampaignGepardGun: range / speed + 10). */
    static final double HEAVY_MAX_T = 110, LIGHT_MAX_T = 80;
    static final ResourceLocation TIMED = new ResourceLocation(CBC, "timed_fuze");
    static final float HEAVY_SPREAD = 0.4f;

    private CampaignCityFlakShot() {}

    /** A light round (CBC flak_autocannon, proximity fuze, tracer) toward aim. */
    static boolean light(ServerLevel l, Vec3 muzzle, Vec3 aim, double range, long source) {
        return CampaignGepardGun.fire(l, muzzle, aim, true, range, source);
    }

    /**
     * A heavy round from start toward aim, timed to burst t ticks after the muzzle (CityFlakAim.solve; start is CityFlakAim.OUT out of
     * it, so that much less): CBCMS antiair_he_shell, else CBC shrapnel_shell.
     */
    static boolean heavy(ServerLevel l, Vec3 start, Vec3 aim, double t, double range, long source) {
        Vec3 dir = aim.subtract(start);
        if (dir.lengthSqr() < 1.0e-6) return false;
        int timer = CityFlakAim.fuze(t - CityFlakAim.OUT / HEAVY_SPEED);
        if (ModList.get().isLoaded(CBCMS) && shell(l, CBCMS, "antiair_he_shell", start, dir, timer, range, source)) return true;
        return shell(l, CBC, "shrapnel_shell", start, dir, timer, range, source);
    }

    /** CBC's timed fuze set to burst after timer ticks; the proximity fuze when this CBC has no timed one; empty when neither. */
    static ItemStack fuze(int timer) {
        Item timed = ForgeRegistries.ITEMS.getValue(TIMED);
        if (timed != null && timed != Items.AIR) {
            ItemStack f = new ItemStack(timed);
            f.getOrCreateTag().putInt("FuzeTimer", timer);
            return f;
        }
        Item near = ForgeRegistries.ITEMS.getValue(CampaignGepardGun.PROXIMITY);
        return near == null || near == Items.AIR ? ItemStack.EMPTY : new ItemStack(near);
    }

    /** The shot at a target at pos moving vel (blocks/tick) from the muzzle: CityFlakAim.solve with this gun's round; null out of reach. */
    static double[] solve(Vec3 muzzle, Vec3 pos, Vec3 vel, boolean heavy) {
        Vec3 p = pos.subtract(muzzle);
        return heavy ? CityFlakAim.solve(p.x, p.y, p.z, vel.x, vel.y, vel.z, HEAVY_SPEED, HEAVY_G, HEAVY_DRAG, HEAVY_MAX_T)
                : CityFlakAim.solve(p.x, p.y, p.z, vel.x, vel.y, vel.z, CampaignGepardGun.SPEED, LIGHT_G, LIGHT_DRAG, LIGHT_MAX_T);
    }

    /** The points of that shot's path to test for blocks (relative to the muzzle; CityFlakAim.path). */
    static double[][] path(double[] sol, boolean heavy) {
        return heavy ? CityFlakAim.path(sol[0], sol[1], sol[2], HEAVY_SPEED, HEAVY_G, HEAVY_DRAG, sol[3])
                : CityFlakAim.path(sol[0], sol[1], sol[2], CampaignGepardGun.SPEED, LIGHT_G, LIGHT_DRAG, sol[3]);
    }

    /** A big-cannon shell made the way its block makes it (getProjectile(level, stack)), timed-fuzed, shot from start. */
    private static boolean shell(ServerLevel l, String mod, String path, Vec3 muzzle, Vec3 dir, int timer, double range, long source) {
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
            ItemStack fuze = fuze(timer);
            if (!fuze.isEmpty()) call(round, "setFuze", ItemStack.class, fuze);
            call(round, "setTracer", boolean.class, true);
            call(round, "setLifetime", int.class, Math.max((int) Math.ceil(range / HEAVY_SPEED), timer) + 20);   // never gone before its fuze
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
}

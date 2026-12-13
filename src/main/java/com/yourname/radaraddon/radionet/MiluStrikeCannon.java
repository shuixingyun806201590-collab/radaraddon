package com.yourname.radaraddon.radionet;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.WeaponFlightChunkSupport;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import rbasamoyai.createbigcannons.munitions.big_cannon.FuzedBigCannonProjectile;

import javax.annotation.Nullable;

/**
 * 场外支援火炮：刷 CBC / 舰炮 HE，碰炸引信。顶层类，禁止内部类型。
 */
public final class MiluStrikeCannon {

    private MiluStrikeCannon() {}

    /** CBC 大炮 HE：运行时按 id 取，避开 compile 期 EntityEntry/registrate。 */
    @Nullable
    public static EntityType<?> cbcHe() {
        return ForgeRegistries.ENTITY_TYPES.getValue(new ResourceLocation("createbigcannons", "he_shell"));
    }

    public static boolean launch(ServerLevel sl, MiluStrikeJob job, MiluStrikeAmmo ammo,
                                 Entity spawned, Vec3 from, Vec3 hit, @Nullable Entity owner, Vec3 vel) {
        return launch(sl, job, ammo, spawned, from, hit, owner, vel, null);
    }

    /** The optional gate runs after setup but before launch hooks or entity insertion. */
    public static boolean launch(ServerLevel sl, MiluStrikeJob job, MiluStrikeAmmo ammo,
                                 Entity spawned, Vec3 from, Vec3 hit, @Nullable Entity owner, Vec3 vel,
                                 @Nullable java.util.function.Predicate<Entity> beforeSpawn) {
        if (sl == null || spawned == null || from == null || hit == null || vel == null) return false;
        spawned.setPos(from.x, from.y, from.z);
        spawned.setNoGravity(false);
        ItemStack fuze = impactFuze();
        if (spawned instanceof FuzedBigCannonProjectile fuzed && !fuze.isEmpty()) {
            fuzed.setFuze(fuze);
        }
        spawned.setDeltaMovement(vel);
        spawned.setYRot((float) (Math.toDegrees(Math.atan2(-vel.x, vel.z))));
        double horiz = Math.sqrt(vel.x * vel.x + vel.z * vel.z);
        spawned.setXRot((float) (Math.toDegrees(-Math.atan2(vel.y, horiz))));
        orient(spawned, vel);
        if (spawned instanceof Projectile p && owner != null) {
            p.setOwner(owner);
        }
        MiluStrikeOps.stamp(spawned, job, ammo, hit);
        if (beforeSpawn != null && !beforeSpawn.test(spawned)) return false;
        BreadMissileVsSafety.rememberLaunchContext(spawned);
        if (!sl.addFreshEntity(spawned)) return false;
        WeaponFlightChunkSupport.pulse(sl, spawned);
        return true;
    }

    private static ItemStack impactFuze() {
        Item impact = ForgeRegistries.ITEMS.getValue(new ResourceLocation("createbigcannons", "impact_fuze"));
        if (impact == null) {
            impact = ForgeRegistries.ITEMS.getValue(new ResourceLocation("createbigcannons", "delayed_impact_fuze"));
            if (impact == null) return ItemStack.EMPTY;
            ItemStack delayed = new ItemStack(impact);
            delayed.getOrCreateTag().putInt("FuzeTimer", 0);
            return delayed;
        }
        return new ItemStack(impact);
    }

    private static void orient(Entity spawned, Vec3 vel) {
        Vec3 dir = vel.lengthSqr() > 1.0e-8 ? vel.normalize() : new Vec3(0.0, -1.0, 0.0);
        try {
            spawned.getClass().getMethod("setOrientation", Vec3.class).invoke(spawned, dir);
        } catch (Throwable ignored) {}
        try {
            spawned.getClass().getMethod("setChargePower", float.class).invoke(spawned, 8.0F);
        } catch (Throwable ignored) {}
    }
}

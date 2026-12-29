package com.yourname.radaraddon.magazine;

import com.yourname.radaraddon.block.entity.MagazineBlockEntity;
import com.yourname.radaraddon.fire.FireSpreadHandler;
import com.yourname.radaraddon.init.ModParticles;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.items.ItemStackHandler;

import java.util.ArrayList;
import java.util.List;

/**
 * M2：弹药库殉爆。
 * <ul>
 *   <li>空库 / 有弹：HP≤25% 均进入倒计时并殉爆</li>
 *   <li>周围方块：CBC 机炮同一套 {@code PartialBlockDamageManager} 耐久裂纹，范围随体积放大</li>
 *   <li>大库（体积≥{@link MagazineConfig#COOKOFF_LARGE_VOLUME}）：核弹级外观，破块仍走 partial</li>
 * </ul>
 */
public final class MagazineCookoff {

    private MagazineCookoff() {}

    public static final String COOKOFF_TAG = "radaraddon_magazine_cookoff";

    public static void tick(MagazineBlockEntity mag) {
        if (mag.getLevel() == null || mag.getLevel().isClientSide) return;
        if (!mag.isController()) return;
        if (mag.isDetonated()) return;

        Level level = mag.getLevel();
        int heat = mag.getHeat();
        boolean wet = isWet(level, mag.getBlockPos());
        if (wet && heat > 0) {
            mag.setHeat(heat - 4);
            heat = mag.getHeat();
        } else if (level instanceof ServerLevel sl && (sl.getGameTime() % 10L) == 0L && isBurning(sl, mag.getBlockPos())) {
            mag.addHeat(MagazineConfig.HEAT_FIRE_STEP, "fire");
            heat = mag.getHeat();
        }

        if (heat >= 40 && level instanceof ServerLevel sl && (sl.getGameTime() & 7L) == 0L) {
            BlockPos p = mag.getBlockPos();
            sl.sendParticles(ParticleTypes.LARGE_SMOKE,
                    p.getX() + 0.5, p.getY() + 1.0, p.getZ() + 0.5,
                    2, 0.3, 0.2, 0.3, 0.01);
        }

        int ammo = countAmmo(mag.getItems());
        if (ammo <= 0) {
            if (mag.isCooking()) {
                mag.cancelCooking();
            }
            if (mag.getHeat() > MagazineConfig.HEAT_VENT_CANCEL) {
                mag.setHeat(MagazineConfig.HEAT_VENT_CANCEL);
            }
            return;
        }

        if (heat >= MagazineConfig.HEAT_FUSE) {
            if (!mag.isCooking()) {
                mag.beginCooking();
                MagazineDiagLog.event(level instanceof ServerLevel sl ? sl : null, "COOKOFF",
                        "fuse pos=" + mag.getBlockPos() + " heat=" + heat
                                + " vol=" + mag.getVolume() + " ammo=" + ammo);
            }
            mag.tickCooking();
            if (level instanceof ServerLevel sl && (sl.getGameTime() & 3L) == 0L) {
                BlockPos p = mag.getBlockPos();
                sl.sendParticles(ParticleTypes.LAVA,
                        p.getX() + 0.5, p.getY() + 0.8, p.getZ() + 0.5,
                        1, 0.2, 0.1, 0.2, 0.0);
                sl.sendParticles(ModParticles.FIRE_SPARK.get(),
                        p.getX() + 0.5, p.getY() + 1.0, p.getZ() + 0.5,
                        3, 0.25, 0.25, 0.25, 0.02);
            }
            if (mag.getCookingTicks() >= MagazineConfig.FUSE_TICKS) {
                detonate(mag);
            }
        } else if (mag.isCooking() && heat < MagazineConfig.HEAT_VENT_CANCEL) {
            mag.cancelCooking();
            MagazineDiagLog.info("COOKOFF", "vent pos=" + mag.getBlockPos());
        }
    }

    public static void detonateZone(ServerLevel level, MagazineZone zone, BlockPos any) {
        if (zone.detonated || !zone.hasExplosiveStock()) return;
        if (com.yourname.radaraddon.tank.TankFeed.vent(level, any, zone)) return;
        zone.detonated = true;
        int volume = zone.volume();
        int energy = zone.energy();
        boolean volumeLarge = volume >= MagazineConfig.COOKOFF_LARGE_VOLUME;
        boolean volumeMid = volume >= MagazineConfig.COOKOFF_MEDIUM_VOLUME;
        int tier = 1;
        if (volumeLarge && energy >= 256) tier = 3;
        else if (volumeMid && energy >= 64) tier = 2;
        else if (volumeLarge && energy >= 64) tier = 2;
        Vec3 center = MagazineDiagSnapshots.worldCenter(level, any);
        if (tier >= 3) {
            MagazineBreadNuke.playSpectacle(level, center);
        } else {
            ShellRackSpectacle.play(level, center,
                    tier == 2 ? ShellRackSpectacle.Scale.MEDIUM : ShellRackSpectacle.Scale.TINY);
        }
        float entityDmg = 8f + energy * 0.02f;
        double blastR = 3.0 + Math.cbrt(Math.max(1, energy));
        for (Entity e : level.getEntitiesOfClass(Entity.class, new AABB(center, center).inflate(blastR), ent -> true)) {
            e.hurt(level.damageSources().explosion(null, null), entityDmg);
        }
        for (BlockPos p : new ArrayList<>(zone.members)) {
            if (level.getBlockState(p).is(com.yourname.radaraddon.RadarAddonMod.AMMO_MAGAZINE.get())) {
                level.removeBlock(p, false);
            }
            for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
                BlockPos n = p.relative(d);
                BlockEntity be = com.yourname.radaraddon.world.ExistingBlockEntities.get(level, n);
                if (be instanceof MagazineBlockEntity other && other.zone() != null && other.zone() != zone) {
                    level.setBlock(n.above(), net.minecraft.world.level.block.Blocks.FIRE.defaultBlockState(), 3);
                    other.zone().ignite();
                }
            }
        }
        for (int i = 0; i < zone.items.getSlots(); i++) zone.items.setStackInSlot(i, ItemStack.EMPTY);
        zone.rack.clear();
    }

    public static void detonate(MagazineBlockEntity mag) {
        detonate(mag, false);
    }

    /**
     * @param forceLarge true 时无视体积，强制大库「核弹外观 + 导弹威力」路径
     */
    public static void detonate(MagazineBlockEntity mag, boolean forceLarge) {
        if (mag.isDetonated()) return;
        Level level = mag.getLevel();
        if (!(level instanceof ServerLevel sl)) return;

        mag.markDetonated();
        BlockPos pos = mag.getBlockPos();
        int volume = Math.max(1, mag.getVolume());
        int ammoCount = countAmmo(mag.getItems());
        boolean large = forceLarge || volume >= MagazineConfig.COOKOFF_LARGE_VOLUME;
        boolean tiny = !forceLarge && volume < MagazineConfig.COOKOFF_MEDIUM_VOLUME;

        Vec3 center = MagazineDiagSnapshots.worldCenter(sl, pos);
        List<BlockPos> members = mag.copyMembers();
        BlockPos blastOrigin = MagazinePartialBlast.centroid(members, pos);
        double blastR = MagazinePartialBlast.radius(volume, ammoCount, members);

        MagazineDiagLog.event(sl, "COOKOFF",
                "DETONATE tier=" + (large ? "LARGE" : tiny ? "TINY" : "MEDIUM")
                        + (forceLarge ? "(forced)" : "")
                        + " pos=" + pos
                        + " world=" + String.format("%.1f,%.1f,%.1f", center.x, center.y, center.z)
                        + " vol=" + volume
                        + " ammo=" + ammoCount
                        + " partialR=" + String.format("%.1f", blastR)
                        + " ship=" + shipIdOf(sl, pos));

        if (large) {
            MagazineBreadNuke.playSpectacle(sl, center);
        } else {
            ShellRackSpectacle.play(sl, center,
                    tiny ? ShellRackSpectacle.Scale.TINY : ShellRackSpectacle.Scale.MEDIUM);
        }

        float entityDmg = 18f + (float) Math.cbrt(volume) * 12f + Math.min(24f, ammoCount * 0.04f);
        for (Entity e : sl.getEntitiesOfClass(Entity.class,
                new AABB(center, center).inflate(blastR), ent -> true)) {
            e.hurt(sl.damageSources().explosion(null, null), entityDmg);
        }

        int fires = Math.min(6, 1 + (int) Math.cbrt(volume));
        for (int i = 0; i < fires; i++) {
            double ox = (sl.random.nextDouble() - 0.5) * Math.min(8.0, blastR * 0.45);
            double oz = (sl.random.nextDouble() - 0.5) * Math.min(8.0, blastR * 0.45);
            FireSpreadHandler.igniteAtImpact(sl, center.add(ox, 0.5, oz));
        }

        clearInventory(mag);
        chainHeat(sl, members, pos);
        for (BlockPos p : members) {
            if (sl.getBlockState(p).is(com.yourname.radaraddon.RadarAddonMod.AMMO_MAGAZINE.get())) {
                sl.removeBlock(p, false);
            }
        }
        MagazinePartialBlast.applyAndSchedule(sl, blastOrigin, volume, ammoCount, members, large, tiny);
        MagazineDiagLog.ok("COOKOFF",
                "structure removed pos=" + pos + " partialR=" + String.format("%.1f", blastR)
                        + " tier=" + (large ? "LARGE" : tiny ? "TINY" : "MEDIUM"));
    }

    private static void clearInventory(MagazineBlockEntity mag) {
        ItemStackHandler h = mag.getItems();
        if (h == null) return;
        for (int i = 0; i < h.getSlots(); i++) {
            h.setStackInSlot(i, ItemStack.EMPTY);
        }
    }

    private static int countAmmo(ItemStackHandler h) {
        if (h == null) return 0;
        int n = 0;
        for (int i = 0; i < h.getSlots(); i++) {
            n += h.getStackInSlot(i).getCount();
        }
        return n;
    }

    /** 引信期间再被直击：立刻殉爆。空库不炸。 */
    public static void trySkipWaitDetonate(MagazineBlockEntity mag) {
        if (mag == null) return;
        MagazineBlockEntity c = mag.getController();
        if (c == null || c.isDetonated() || !c.isCooking()) return;
        if (countAmmo(c.getItems()) <= 0) return;
        detonate(c);
    }

    private static boolean isWet(Level level, BlockPos pos) {
        if (level.isRainingAt(pos.above())) return true;
        return level.getBlockState(pos).getFluidState().isSource()
                || !level.getFluidState(pos.above()).isEmpty();
    }

    private static boolean isBurning(ServerLevel level, BlockPos pos) {
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
            if (level.getBlockState(pos.relative(d)).is(net.minecraft.world.level.block.Blocks.FIRE)) {
                return true;
            }
        }
        return false;
    }

    private static void chainHeat(ServerLevel sl, List<BlockPos> members, BlockPos origin) {
        int r = MagazineConfig.CHAIN_RANGE;
        com.yourname.radaraddon.world.ExistingBlockEntities.forEach(sl, origin, r, 2, r, be -> {
            if (!(be instanceof MagazineBlockEntity other)) return;
            MagazineBlockEntity c = other.getController();
            if (c == null || c.isDetonated()) return;
            for (BlockPos m : members) {
                if (m.equals(c.getBlockPos())) return;
            }
            c.addHeat(MagazineConfig.HEAT_CHAIN, "chain@" + origin);
        });
    }

    public static boolean isProjectileReason(String reason) {
        if (reason == null) return false;
        String r = reason.toLowerCase();
        return r.contains("cbc_proj") || r.contains("cbc_big") || r.contains("cbc_auto")
                || r.contains("projectile");
    }

    private static long shipIdOf(ServerLevel level, BlockPos pos) {
        if (!VS2ReflectionHelper.isVS2Present()) return 0;
        return VS2ReflectionHelper.getShipId(VS2ReflectionHelper.getShipManagingPos(level, pos));
    }
}

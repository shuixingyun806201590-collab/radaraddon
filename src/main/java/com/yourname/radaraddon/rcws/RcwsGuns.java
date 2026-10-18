package com.yourname.radaraddon.rcws;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import com.yourname.radaraddon.vs2.WorldShipRayKind;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/** 遥控站和轻型吊舱共用的射线射击。不扫全船，不新建方块实体。 */
public final class RcwsGuns {

    private RcwsGuns() {}

    public static void hitscan(ServerLevel level, Vec3 from, Vec3 look, double range, float damage,
                               @Nullable Entity owner, boolean cannon, long skipShipId) {
        if (level == null || from == null || look == null) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
        if (look.lengthSqr() < 1.0E-6) return;
        if (Math.abs(from.x) > 8.0E6 || Math.abs(from.z) > 8.0E6) return;
        Vec3 dir = look.normalize();
        Vec3 to = from.add(dir.scale(range));
        WorldShipRayHit hit = WorldShipRayClip.clip(level, from, to, skipShipId);
        boolean block = hit != null && hit.kind() != WorldShipRayKind.MISS && hit.location() != null;
        double limit = block ? from.distanceTo(hit.location()) : range;
        Vec3 end = from.add(dir.scale(Math.max(0.0, limit)));
        Vec3 body = strikeLiving(level, from, end, owner, null, damage);
        Vec3 at = body != null ? body : (block ? hit.location() : to);
        if (cannon) RcwsFireFx.cannonMuzzle(level, from, dir);
        else RcwsFireFx.machineGun(level, from, dir, at, body != null || block);
        level.playSound(null, from.x, from.y, from.z,
                cannon ? SoundEvents.GENERIC_EXPLODE : MianbaosModernwarfareModSounds.NEW_MACHINEGUN_FIRE.get(),
                SoundSource.BLOCKS, cannon ? 0.55F : 1.4F, cannon ? 1.4F : 1.0F);
        if (body != null) return;
        if (!cannon) chipSoft(level, from, hit);
    }

    /**
     * 射线先打到的生物。方块命中点当作终点，打不穿墙。
     *
     * @return 命中点。没有生物就返回 null
     */
    public static Vec3 strikeLiving(ServerLevel level, Vec3 from, Vec3 to, @Nullable Entity owner,
                                    @Nullable java.util.UUID ownerId, float damage) {
        if (level == null || from == null || to == null || from.distanceToSqr(to) < 1.0E-4) return null;
        AABB scan = new AABB(from, to).inflate(1.0);
        return strikeLiving(level, from, to, owner, ownerId, damage,
                level.getEntitiesOfClass(LivingEntity.class, scan, LivingEntity::isAlive));
    }

    /** Same clip as {@link #strikeLiving}, against a list already queried this tick. */
    public static Vec3 strikeLiving(ServerLevel level, Vec3 from, Vec3 to, @Nullable Entity owner,
                                    @Nullable java.util.UUID ownerId, float damage,
                                    java.util.List<LivingEntity> living) {
        return strikeLiving(level, from, to, owner, ownerId, damage, living, 0L);
    }

    public static Vec3 strikeLiving(ServerLevel level, Vec3 from, Vec3 to, @Nullable Entity owner,
            @Nullable java.util.UUID ownerId, float damage, java.util.List<LivingEntity> living, long shot) {
        if (level == null || from == null || to == null || living == null) return null;
        if (from.distanceToSqr(to) < 1.0E-4) return null;
        LivingEntity best = null;
        Vec3 bestAt = null;
        double bestD = Double.MAX_VALUE;
        for (LivingEntity body : living) {
            if (body == null || !body.isAlive()) continue;
            if (owner != null && body == owner) continue;
            if (ownerId != null && ownerId.equals(body.getUUID())) continue;
            var clip = body.getBoundingBox().inflate(0.2).clip(from, to);
            if (clip.isEmpty()) continue;
            Vec3 at = clip.get();
            double d = at.distanceToSqr(from);
            if (d < 0.16 || d >= bestD) continue;
            best = body;
            bestAt = at;
            bestD = d;
        }
        if (best == null || bestAt == null) return null;
        DamageSource src = owner instanceof Player player
                ? level.damageSources().playerAttack(player)
                : level.damageSources().explosion(null, null);
        com.yourname.radaraddon.deadlystrike.DsHurtReceipts.hurtWithShot(shot, best, src, damage);
        return bestAt;
    }

    /** 机枪只拆硬度不超过木板（2.0）的方块。更硬的留下。 */
    public static void chipSoft(ServerLevel level, Vec3 from, WorldShipRayHit hit) {
        if (hit == null || hit.kind() == WorldShipRayKind.MISS || hit.blockPos() == null) return;
        BlockPos pos = hit.blockPos();
        if (!level.isLoaded(pos)) return;
        if (from != null && from.distanceToSqr(Vec3.atCenterOf(pos)) < 2.25) return;
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) return;
        float hard = state.getDestroySpeed(level, pos);
        if (hard < 0.0F || hard > 2.0F) return;
        com.yourname.radaraddon.destruction.WeaponDestructionService.damageCell(level,pos,10,true);
    }
}

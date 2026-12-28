package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.WeaponFlightChunkSupport;
import com.yourname.radaraddon.bread.BombFallAudio;
import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.combat.MunitionAirburst;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 原版箭矢 {@code tickDespawn} 在 inGround 后 1200 tick discard。
 * 雷达弹药按燃油/包线自毁，不走这条寿命。
 * <p>
 * 飞行导弹/航弹可被弹丸打中；弹×弹相撞时两边都炸。
 * <p>
 * 本工程 Mixin AP 无法 official→SRG，运行时方法名是 {@code m_6901_}。
 * <p>
 * VS 默认 {@code vs$shouldDrag=true}：船上出生的弹进船坞 section。
 * 钉世界 / 全局 {@code false} 已整段回滚（出膛会进船坞坐标消失）。
 * 本模组 chunkload 弹：出管前几 tick 或仍嵌发射舰体素时跟船；出腔后 false，
 * 否则飞过船体时会被拖进船坞，看起来走三步退两步。CBC/原版箭仍默认 true。
 */
@Mixin(AbstractArrow.class)
public abstract class MixinAbstractArrowMunitionLife {

    public boolean vs$shouldDrag() {
        Entity self = (Entity) (Object) this;
        // Handheld RPGs sweep in world space before moving; VS must not drag them into target shipyard sections.
        if (com.yourname.radaraddon.bread.rpg.BreadRpgFlight.isRocket(self)) return false;
        if (!WeaponFlightChunkSupport.isChunkloadWeapon(self)) {
            return true;
        }
        // 航弹已叠舰速，再拖进船坞会在空 AABB 里世界↔船坞来回抽。
        if (BombFallAudio.isBombClass(self)) {
            return false;
        }
        // 弹道导弹占船坞体素 chunk 时，离架 VS 会 unwatch 那一格，重进存档才恢复投影。
        if (self instanceof com.yourname.radaraddon.ordnance.OrdinanceMissileEntity) {
            return false;
        }
        if (self.tickCount < BreadMissileVsSafety.EJECT_NOCLIP_TICKS) {
            return true;
        }
        try {
            if (!VS2ReflectionHelper.isLiveMinecraftLevel(self.level())) {
                return false;
            }
            return BreadMissileVsSafety.occupyingLaunchShip(self);
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Inject(method = {"setPos", "m_6034_"}, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void radar$pinWorldPos(double x, double y, double z, CallbackInfo ci) {
        if (BreadMissileVsSafety.handlePinnedSetPos((Entity) (Object) this, x, y, z)) {
            ci.cancel();
        }
    }

    /** Low-TPS client smoothing for directly fired rounds (ArrowPacketSmoothing): record every position packet. */
    @Inject(method = {"lerpTo", "m_6453_"}, at = @At("HEAD"), remap = false, require = 0)
    private void radar$notePositionPacket(double x, double y, double z, float yRot, float xRot, int steps, boolean teleport, CallbackInfo ci) {
        com.yourname.radaraddon.munition.ArrowPacketSmoothing.onPacket((Entity) (Object) this, x, y, z, teleport);
    }

    @Inject(method = {"tick", "m_8119_"}, at = @At("RETURN"), remap = false, require = 0)
    private void radar$smoothSlowServer(CallbackInfo ci) {
        com.yourname.radaraddon.munition.ArrowPacketSmoothing.afterTick((Entity) (Object) this);
    }

    @Inject(method = {"lerpTo", "m_6453_"}, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void radar$snapWeaponLerp(double x, double y, double z, float yRot, float xRot, int steps, boolean teleport, CallbackInfo ci) {
        AbstractArrow self = (AbstractArrow) (Object) this;
        if (self.level() == null || !self.level().isClientSide()) return;
        if (!WeaponFlightChunkSupport.shouldPinWorldFlight(self)) return;
        double jump = self.position().distanceToSqr(x, y, z);
        Vec3 vel = self.getDeltaMovement();
        Vec3 delta = new Vec3(x - self.getX(), y - self.getY(), z - self.getZ());
        boolean rewind = vel.lengthSqr() > 0.04 && delta.lengthSqr() > 0.25 && delta.dot(vel) < 0.0;
        boolean yard = VS2ReflectionHelper.isOfficialShipyardChunk(
                self.level(), Mth.floor(x) >> 4, Mth.floor(z) >> 4);
        boolean fast = vel.lengthSqr() > 4.0;
        boolean spawn = self.tickCount < 4;
        if (!yard && self instanceof com.yourname.radaraddon.fleet.FleetCruisemissileEntity) {
            com.yourname.radaraddon.munition.MissilePacketPose.apply(self, x, y, z, yRot, xRot, teleport);
            ci.cancel();
            return;
        }
        if (!(teleport || rewind || yard || fast || spawn || jump > 256.0)) return;
        self.setPos(x, y, z);
        self.setYRot(yRot);
        self.setXRot(xRot);
        BreadMissileVsSafety.snapOldTransform(self);
        ci.cancel();
    }

    @Inject(method = {"shoot", "m_6686_"}, at = @At("RETURN"), remap = false, require = 0)
    private void radar$snapShootLook(double x, double y, double z, float velocity, float inaccuracy, CallbackInfo ci) {
        AbstractArrow self = (AbstractArrow) (Object) this;
        if (!WeaponFlightChunkSupport.shouldPinWorldFlight(self)) return;
        BreadMissileVsSafety.alignLookToDir(self, new Vec3(x, y, z), true);
        BreadMissileVsSafety.snapOldTransform(self);
    }

    /**
     * 出腔后还停在船坞坐标时，原版 clip 会从船坞打到主世界，VS 报 sus 并把 Get Entities 打穿。
     */
    @Inject(method = {"tick", "m_8119_"}, at = @At("HEAD"), remap = false, require = 0)
    private void radar$warpYardMissile(CallbackInfo ci) {
        AbstractArrow self = (AbstractArrow) (Object) this;
        if (self.level() == null || self.level().isClientSide()) return;
        if (!(self.level() instanceof ServerLevel sl)) return;
        if (!WeaponFlightChunkSupport.isChunkloadWeapon(self)) return;
        if (BombFallAudio.isBombClass(self)) return;
        boolean ordinance = self instanceof com.yourname.radaraddon.ordnance.OrdinanceMissileEntity;
        boolean vls = false;
        if (!ordinance) {
            String n = (self.getType().toShortString() + " " + self.getClass().getName()).toLowerCase();
            vls = n.contains("groundmissile") || n.contains("groundnuclear") || n.contains("ground_nuclear");
            if (!vls && self.tickCount < BreadMissileVsSafety.EJECT_NOCLIP_TICKS) return;
            if (!vls) {
                try {
                    if (BreadMissileVsSafety.occupyingLaunchShip(self)) return;
                } catch (Throwable ignored) {
                }
            }
        }
        Vec3 here = self.position();
        if (here == null || !com.yourname.radaraddon.vs2.VS2ShipOps.looksLikeShipyardCoord(here)) return;
        Vec3 world = VS2ReflectionHelper.worldPosForFlightTicket(sl, here.x, here.y, here.z);
        if (world == null || com.yourname.radaraddon.vs2.VS2ShipOps.looksLikeShipyardCoord(world)) return;
        self.setPos(world.x, world.y, world.z);
        Vec3 v = self.getDeltaMovement();
        if (v != null && v.lengthSqr() > 64.0 * 64.0) {
            self.setDeltaMovement(v.normalize().scale(64.0));
        }
    }

    /**
     * 航弹速度若被船坞/世界坐标混成每 tick 上千格，{@code Level#clip} 会沿射线把世界 tick 走死。
     * 挂载投弹继承载机速度，容纳挂点的弹射分量。
     */
    @Inject(method = {"tick", "m_8119_"}, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void radar$capBombStep(CallbackInfo ci) {
        AbstractArrow self = (AbstractArrow) (Object) this;
        if (!BombFallAudio.isBombClass(self)) return;
        Vec3 v = self.getDeltaMovement();
        if (v == null || !Double.isFinite(v.x) || !Double.isFinite(v.y) || !Double.isFinite(v.z)) {
            self.setDeltaMovement(Vec3.ZERO);
        } else {
            double len2 = v.lengthSqr();
            double cap = com.yourname.radaraddon.munition.BombReleaseKinematics.SPEED_CAP
                    + com.yourname.radaraddon.munition.BombReleaseKinematics.EJECT_DOWN
                    + com.yourname.radaraddon.munition.BombReleaseKinematics.HANG_PUSH;
            if (len2 > cap * cap) {
                self.setDeltaMovement(v.scale(cap / Math.sqrt(len2)));
            }
        }
        double x = self.getX();
        double z = self.getZ();
        if (!Double.isFinite(x) || !Double.isFinite(z) || Math.abs(x) > 8.0e6 || Math.abs(z) > 8.0e6) {
            self.discard();
            ci.cancel();
            return;
        }
        if (self.level() instanceof ServerLevel sl
                && !com.yourname.radaraddon.world.ChunkFreeWeapons.active(self)
                && sl.getChunkSource().getChunkNow(Mth.floor(x) >> 4, Mth.floor(z) >> 4) == null) {
            ci.cancel();
        }
    }

    /** Ship-relative hull contact for our arrow munitions (HullContactFuze; user 10-21 rounds passing through ships). */
    @Inject(method = {"tick", "m_8119_"}, at = @At("RETURN"), remap = false, require = 0)
    private void radar$hullContactFuze(CallbackInfo ci) {
        com.yourname.radaraddon.munition.HullContactFuze.afterArrowTick((AbstractArrow) (Object) this);
    }

    @Inject(method = {"tick", "m_8119_"}, at = @At("RETURN"), remap = false, require = 0)
    private void radar$restoreMuzzleLook(CallbackInfo ci) {
        AbstractArrow self = (AbstractArrow) (Object) this;
        if (!WeaponFlightChunkSupport.shouldPinWorldFlight(self)) return;
        BreadMissileVsSafety.restoreMuzzleLook(self);
    }

    @Inject(method = {"tickDespawn", "m_6901_"}, at = @At("HEAD"), cancellable = true, remap = false)
    private void radar$munitionDespawn(CallbackInfo ci) {
        AbstractArrow self = (AbstractArrow) (Object) this;
        if (WeaponFlightChunkSupport.isChunkloadWeapon(self)) {
            ci.cancel();
        }
    }

    /** 1.20.1 没有 {@code canBeHitByProjectile}；可拾取判定在 {@link MixinEntityMunitionPickable}。 */
    @Inject(method = {"onHitEntity", "m_5790_"}, at = @At("HEAD"), remap = false)
    private void radar$hitOtherMunition(EntityHitResult hit, CallbackInfo ci) {
        if (hit == null) return;
        Entity target = hit.getEntity();
        if (!MunitionAirburst.canBeStruck(target)) return;
        AbstractArrow self = (AbstractArrow) (Object) this;
        if (MunitionAirburst.sameLauncher(self, target)) return; // own salvo (also kept out by MixinProjectileSameLauncher)
        if (MunitionAirburst.isVulnerableMunition(self)) {
            MunitionAirburst.detonate(target);
            return;
        }
        MunitionAirburst.applyHits(target, CombatRangeConfig.AIRBURST_AUTO_HITS, true, self);
    }
}

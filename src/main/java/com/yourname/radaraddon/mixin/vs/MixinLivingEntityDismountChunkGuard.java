package com.yourname.radaraddon.mixin.vs;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 修补 VS 2.3.0-beta.10 {@code dismount_dead_entities.MixinLivingEntity}
 * 在区块卸载时强制重新加载区块（社区 #806）。
 *
 * <p>反编译 beta.10：传送门分支已有 {@code isLoaded}；死载具分支
 * {@code !self.isRemoved() && vehicle.isRemoved()} 无门闩即进 shipyard 查询。
 *
 * <p>本工程 Mixin AP 无法为原版方法生成 official→SRG 映射（现有 mixin 均
 * {@code remap=false}），故对 {@code stopRiding}/{@code m_8127_} 双名注入：
 * 在调用 private {@code dismountVehicle}（VS 注入点）之前 cancel，改为安全
 * {@code removeVehicle + dismountTo}。
 */
@Mixin(value = LivingEntity.class, priority = 2000)
public abstract class MixinLivingEntityDismountChunkGuard {

    @Inject(
            method = {"stopRiding", "m_8127_"},
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private void radaraddon$guardDismountOnUnload(CallbackInfo ci) {
        LivingEntity self = (LivingEntity) (Object) this;
        Entity vehicle = self.getVehicle();
        if (vehicle == null) return;

        Level level = self.level();
        if (level == null || level.isClientSide) return;

        // 对齐 VS 进入死载具/船坞体的条件
        if (self.isRemoved() || !vehicle.isRemoved()) return;

        BlockPos vehiclePos = vehicle.blockPosition();
        BlockPos selfPos = self.blockPosition();
        if (level.isLoaded(vehiclePos) && level.isLoaded(selfPos)) return;

        // 区块未加载：跳过 LivingEntity.dismountVehicle（及其中的 VS mixin）
        self.removeVehicle();
        self.dismountTo(self.getX(), self.getY(), self.getZ());
        ci.cancel();
    }
}

package com.yourname.radaraddon.mixin.cbc;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.MagazineBlockEntity;
import com.yourname.radaraddon.magazine.MagazineDiagLog;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rbasamoyai.createbigcannons.base.PartialBlockDamageManager;

import java.util.function.BiConsumer;

/**
 * CBC 机炮/炮弹 partial 破块 → 弹药库 HP。
 * AP/MG 不走 ExplosionEvent，只走 {@link PartialBlockDamageManager#damageBlock}。
 * <p>
 * CBC ≤5.8 用 int added；CBC 5.11+ 改为 float。双注入 require=0 兼容两端。
 */
@Mixin(value = PartialBlockDamageManager.class, remap = false)
public class MixinPartialBlockDamageManager {

    @Inject(
            method = "damageBlock(Lnet/minecraft/core/BlockPos;ILnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;Ljava/util/function/BiConsumer;)Z",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0
    )
    private void radaraddon$magazineAbsorbCbcInt(
            BlockPos pos,
            int added,
            BlockState state,
            Level level,
            BiConsumer<Level, BlockPos> onDestroy,
            CallbackInfoReturnable<Boolean> cir
    ) {
        absorb(pos, added, state, level, cir);
    }

    @Inject(
            method = "damageBlock(Lnet/minecraft/core/BlockPos;ILnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;)Z",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0
    )
    private void radaraddon$magazineAbsorbCbcIntNoCb(
            BlockPos pos,
            int added,
            BlockState state,
            Level level,
            CallbackInfoReturnable<Boolean> cir
    ) {
        absorb(pos, added, state, level, cir);
    }

    @Inject(
            method = "damageBlock(Lnet/minecraft/core/BlockPos;FLnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;Ljava/util/function/BiConsumer;)Z",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0
    )
    private void radaraddon$magazineAbsorbCbcFloat(
            BlockPos pos,
            float added,
            BlockState state,
            Level level,
            BiConsumer<Level, BlockPos> onDestroy,
            CallbackInfoReturnable<Boolean> cir
    ) {
        absorb(pos, added, state, level, cir);
    }

    private static void absorb(
            BlockPos pos,
            float added,
            BlockState state,
            Level level,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (level == null || level.isClientSide) return;
        if (com.yourname.radaraddon.diag.RadarDiagGate.on()) {
            com.yourname.radaraddon.diag.RadarDiagWeapons.kinetic();
        }
        try {
            if (com.yourname.radaraddon.strike.StrikeZoneOps.protectsBlocks(level, pos)) {
                cir.setReturnValue(false);
                return;
            }
        } catch (Throwable ignored) {}
        if (state == null || !state.is(RadarAddonMod.AMMO_MAGAZINE.get())) return;
        com.yourname.radaraddon.magazine.MagazineBreakCause.markAp(pos);
    }
}

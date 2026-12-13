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

    @org.spongepowered.asm.mixin.Unique
    private static boolean radar$isTrack(BlockState state) {
        net.minecraft.resources.ResourceLocation id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return id != null && "radaraddon".equals(id.getNamespace())
                && ("track_light".equals(id.getPath()) || "track_heavy".equals(id.getPath()) || "track_heavy_interleave".equals(id.getPath())
                    || "track_light_christie".equals(id.getPath()) || "track_heavy_christie".equals(id.getPath())
                    || "track_heavy_vvss".equals(id.getPath()) || "track_heavy_vvss_big".equals(id.getPath()) || "track_heavy_interleave_big".equals(id.getPath()) || "track_big_idler".equals(id.getPath())
                    || "track_big_sprocket".equals(id.getPath()) || id.getPath().startsWith("track_giant_"));
    }

    /** WD-1 车轮 / 汽车轮胎 / 起落架机轮的 13 个注册名（按注册名判，不硬引本模组实现）。 */
    @org.spongepowered.asm.mixin.Unique
    private static boolean radar$isWheel(BlockState state) {
        net.minecraft.resources.ResourceLocation id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (id == null || !"radaraddon".equals(id.getNamespace())) return false;
        String p = id.getPath();
        return "standard_wheel".equals(p) || "car_tire_small".equals(p) || "car_tire_medium".equals(p) || "car_tire_large".equals(p)
                || "landing_gear_nose".equals(p) || "landing_gear_main".equals(p) || "landing_gear_tail".equals(p)
                || "landing_gear_flat".equals(p) || "landing_gear_tandem".equals(p) || "landing_gear_pod".equals(p)
                || "landing_gear_nose_big".equals(p) || "landing_gear_main_big".equals(p) || "landing_gear_tail_big".equals(p);
    }

    /** WD-1 车轮格是否受保护：反射 TrackArmorBridge.wheelProtected(Level, BlockPos)（找法同 MixinAbstractBigCannonProjectile 的履带桥）；反射失败按保护。 */
    @org.spongepowered.asm.mixin.Unique
    private static volatile java.lang.reflect.Method radar$wheelM;
    @org.spongepowered.asm.mixin.Unique
    private static volatile boolean radar$wheelLooked;
    @org.spongepowered.asm.mixin.Unique
    private static volatile boolean radar$wheelWarned;

    @org.spongepowered.asm.mixin.Unique
    private static boolean radar$wheelProtected(Level level, BlockPos pos) {
        if (!radar$wheelLooked) {
            java.lang.reflect.Method m = null;
            try {
                ClassLoader cl = Thread.currentThread().getContextClassLoader();
                Object inst = net.minecraftforge.fml.ModList.get().getModContainerById("radaraddon")
                        .map(net.minecraftforge.fml.ModContainer::getMod).orElse(null);
                if (inst != null) cl = inst.getClass().getClassLoader();
                m = Class.forName("com.yourname.radaraddon.vehicle.wheel.TrackArmorBridge", true, cl)
                        .getMethod("wheelProtected", Level.class, BlockPos.class);
            } catch (Throwable t) {
                org.slf4j.LoggerFactory.getLogger("radaraddon").warn("[radaraddon] WD-1 wheel bridge lookup failed; wheel cells keep CBC cracks off (treated as protected)", t);
            }
            radar$wheelM = m;
            radar$wheelLooked = true;
        }
        java.lang.reflect.Method m = radar$wheelM;
        if (m == null) return true;
        try {
            return Boolean.TRUE.equals(m.invoke(null, level, pos));
        } catch (Throwable t) {
            if (!radar$wheelWarned) {
                radar$wheelWarned = true;
                org.slf4j.LoggerFactory.getLogger("radaraddon").warn("[radaraddon] WD-1 wheel bridge call failed; treated as protected", t);
            }
            return true;
        }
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
        if (added > 0 && level instanceof ServerLevel server && state != null) radar$guardCoreHit(server, pos, state);
        // TR-4 兜底：履带格不攒 CBC 裂纹（穿甲在弹丸命中处已按履带耐久算，爆炸不伤履带）；按注册名判，不硬引本模组实现
        if (state != null && radar$isTrack(state)) {
            cir.setReturnValue(false);
            return;
        }
        // WD-1 兜底：车轮 / 汽车轮胎 / 起落架机轮在车上时同样不攒裂纹（按注册名判，再经桥问保护；轮子打飞后剩下的支柱照常攒）
        if (state != null && radar$isWheel(state) && radar$wheelProtected(level, pos)) {
            cir.setReturnValue(false);
            return;
        }
        if (state == null || !state.is(RadarAddonMod.AMMO_MAGAZINE.get())) return;
        com.yourname.radaraddon.magazine.MagazineBreakCause.markAp(pos);
    }

    @org.spongepowered.asm.mixin.Unique private static java.lang.reflect.Method radar$guardHit;
    @org.spongepowered.asm.mixin.Unique private static boolean radar$guardLooked, radar$guardWarned;

    /** A damaged core is fatal even when this partial-damage contribution did not remove its block. */
    @org.spongepowered.asm.mixin.Unique
    private static void radar$guardCoreHit(ServerLevel level, BlockPos pos, BlockState state) {
        String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        if (!"radaraddon:ground_ai_core".equals(id) && !"taov_core:ai_manager".equals(id)
                && !"taov_core:ai_schematic".equals(id) && !"vscontrolcraft:ai_manager".equals(id)
                && !"vscontrolcraft:ai_schematic".equals(id)) return;
        try {
            if (!radar$guardLooked) {
                radar$guardLooked = true;
                Object mod = net.minecraftforge.fml.ModList.get().getModContainerById("radaraddon")
                        .map(net.minecraftforge.fml.ModContainer::getMod).orElse(null);
                ClassLoader cl = mod == null ? Thread.currentThread().getContextClassLoader() : mod.getClass().getClassLoader();
                radar$guardHit = Class.forName("com.yourname.radaraddon.ai.ground.guards.GroundGuardCasualties", true, cl)
                        .getMethod("hit", ServerLevel.class, BlockPos.class);
            }
            if (radar$guardHit != null) radar$guardHit.invoke(null, level, pos);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            if (!radar$guardWarned) {
                radar$guardWarned = true;
                org.slf4j.LoggerFactory.getLogger("radaraddon").warn("Guard CBC core-hit hook failed", error);
            }
        }
    }
}

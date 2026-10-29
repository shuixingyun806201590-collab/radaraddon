package com.yourname.radaraddon.mixin.cbc;

import java.lang.reflect.Method;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rbasamoyai.createbigcannons.block_hit_effects.BlockHitEffect;
import rbasamoyai.createbigcannons.block_hit_effects.ProjectileHitEffect;

/** 客户端命中显示替换；外部类织入只反射桥接，不硬链本模组实现。 */
@Mixin(value = BlockHitEffect.class, remap = false)
public abstract class MixinAutocannonImpactVisual {
    @Unique private static Method radar$visual;
    @Unique private static boolean radar$looked, radar$warned;

    @Inject(method = "playEffect", at = @At("HEAD"), cancellable = true, remap = false)
    private void radar$impact(Level level, boolean deflect, boolean force, double x, double y, double z,
                              double dx, double dy, double dz, EntityType<?> type, BlockState state,
                              ProjectileHitEffect properties, CallbackInfo ci) {
        try {
            if (!radar$looked) {
                radar$looked = true;
                Object mod = net.minecraftforge.fml.ModList.get().getModContainerById("radaraddon").orElseThrow().getMod();
                radar$visual = Class.forName("com.yourname.radaraddon.client.StrafeImpactFx", true, mod.getClass().getClassLoader())
                        .getMethod("block", Object.class, Level.class, boolean.class, double.class, double.class, double.class,
                                double.class, double.class, double.class, EntityType.class, BlockState.class, Object.class);
            }
            if (radar$visual != null && Boolean.TRUE.equals(radar$visual.invoke(null, this, level, deflect, x, y, z, dx, dy, dz, type, state, properties))) ci.cancel();
        } catch (ReflectiveOperationException | RuntimeException ex) {
            if (!radar$warned) {
                radar$warned = true;
                org.slf4j.LoggerFactory.getLogger("radaraddon").warn("[StrafeFX] 命中显示桥接失败，保留CBC原显示", ex);
            }
        }
    }
}

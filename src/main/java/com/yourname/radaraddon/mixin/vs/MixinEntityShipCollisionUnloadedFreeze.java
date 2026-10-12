package com.yourname.radaraddon.mixin.vs;

import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.valkyrienskies.mod.common.util.EntityShipCollisionUtils;

/**
 * VS {@code MixinEntity.beforeMove} 在 {@code isCollidingWithUnloadedShips} 为真时
 * 直接 {@code cancel} 整段 {@code Entity.move}：人只要碰到船的世界 AABB（F3+B 紫框），
 * 船坞 chunk 未加载就会只能转视角。空盒子不该冻人；船体素仍走
 * {@code adjustEntityMovementForShipCollisions}。
 * <p>
 * 禁止内部类。
 */
@Mixin(value = EntityShipCollisionUtils.class, remap = false, priority = 1200)
public abstract class MixinEntityShipCollisionUnloadedFreeze {

    @Inject(
            method = "isCollidingWithUnloadedShips",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private static void radaraddon$skipEmptyWorldAabbFreeze(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(false);
    }
}

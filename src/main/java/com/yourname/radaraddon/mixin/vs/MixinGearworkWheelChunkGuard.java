package com.yourname.radaraddon.mixin.vs;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

@Pseudo
@Mixin(targets = "com.verr1.gearwork.content.wheel.GearworkWheelBlockEntityBase", remap = false)
public abstract class MixinGearworkWheelChunkGuard {
    @Inject(method = "serverTrackTick(Lnet/minecraft/core/Direction;)V", at = @At("HEAD"),
            cancellable = true, remap = false, require = 0)
    private void radar$guardWheel(Direction dir, CallbackInfo ci) {
        BlockEntity wheel = (BlockEntity) (Object) this;
        if (!(wheel.getLevel() instanceof ServerLevel level)) return;
        var pos = wheel.getBlockPos();
        var ship = VsPhysics.deviceCarrier(level, pos);
        if (ship != null && !VsPhysics.isStaticNow(ship)) {
            Vec3 world = VsPhysics.deviceWorldPoint(ship, pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5);
            if (Double.isFinite(world.lengthSqr())) {
                int x = Mth.floor(world.x) >> 4, z = Mth.floor(world.z) >> 4;
                for (int i = x - 1; i <= x + 1; i++) for (int k = z - 1; k <= z + 1; k++) {
                    if (level.getChunkSource().getChunkNow(i, k) == null) {
                        VsPhysics.wheelSkipped();
                        ci.cancel();
                        return;
                    }
                }
                return;
            }
        }
        VsPhysics.wheelSkipped();
        ci.cancel();
    }

    // The suspension ray may also cross a different ship's unloaded columns.
    @Inject(method = "serverTrackTick(Lnet/minecraft/core/Direction;)V", cancellable = true,
            at = @At(value = "INVOKE", target = "Lcom/verr1/gearwork/content/wheel/GearworkWheelBlockEntityBase;clipAndResolve("
                    + "Lorg/valkyrienskies/core/api/ships/ServerShip;Lnet/minecraft/core/Direction$Axis;"
                    + "Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;)"
                    + "Lcom/verr1/gearwork/content/wheel/GearworkWheelBlockEntityBase$ClipResult;"),
            locals = LocalCapture.CAPTURE_FAILSOFT, require = 0, remap = false)
    private void radar$guardSegment(Direction dir, CallbackInfo ci, Vec3 start, Direction.Axis axis,
            double rest, float rpm, double travel, org.valkyrienskies.core.api.ships.ServerShip ship,
            Vec3 normal, Vec3 origin, float steering, float delta, @org.spongepowered.asm.mixin.injection.Coerce Object forward,
            float horizontal, float axial, Vec3 future, Vec3 offset) {
        if (!(((BlockEntity) (Object) this).getLevel() instanceof ServerLevel level)) return;
        Vec3 from = origin.add(offset).add(future);
        if (!VsPhysics.wheelRayReady(level, from, from.add(normal))) {
            VsPhysics.wheelSkipped();
            ci.cancel();
        }
    }
}

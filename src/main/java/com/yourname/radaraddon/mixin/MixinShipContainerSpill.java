package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.debug.CombatPerfProbe;
import com.yourname.radaraddon.destruction.DestructionDrops;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Consume the same inventory stack vanilla would split, before creating transient entities.
 * Modded containers that bypass Containers still go through the scoped join veto. */
@Mixin(Containers.class)
public abstract class MixinShipContainerSpill {
    @Inject(method = {"dropItemStack(Lnet/minecraft/world/level/Level;DDDLnet/minecraft/world/item/ItemStack;)V",
            "m_18992_(Lnet/minecraft/world/level/Level;DDDLnet/minecraft/world/item/ItemStack;)V"},
            at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void radaraddon$consumeShipCargo(Level level, double x, double y, double z,
                                                   ItemStack stack, CallbackInfo ci) {
        if (level.isClientSide || !DestructionDrops.suppressShipSpill()) return;
        if (!stack.isEmpty()) {
            stack.setCount(0);
            CombatPerfProbe.count(CombatPerfProbe.SHIP_STACKS);
        }
        ci.cancel();
    }
}

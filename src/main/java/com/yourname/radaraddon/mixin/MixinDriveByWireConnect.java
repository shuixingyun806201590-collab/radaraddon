package com.yourname.radaraddon.mixin;

import edn.stratodonut.drivebywire.wire.ShipWireNetworkManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A newly created sink starts at zero even if its source was already high. */
@Mixin(value=ShipWireNetworkManager.class,remap=false)
public abstract class MixinDriveByWireConnect {
    @Inject(method="createConnection(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;"
            +"Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;Ljava/lang/String;)"
            +"Ledn/stratodonut/drivebywire/wire/ShipWireNetworkManager$CONNECTION_RESULT;",
            at=@At("RETURN"),require=0,remap=false)
    private static void radaraddon$sourceConnected(Level level,BlockPos source,BlockPos sink,Direction face,
            String channel,CallbackInfoReturnable<ShipWireNetworkManager.CONNECTION_RESULT> result) {
        if (!(level instanceof ServerLevel server) || !result.getReturnValue().isSuccess()
                || !server.getServer().isSameThread() || !server.hasChunkAt(source)) return;
        var be=server.getBlockEntity(source);
        // Call the local BE event directly. No dependency from the external manager to addon classes.
        if (be!=null && be.getClass().getName().equals("com.yourname.radaraddon.testflight.craft.SeatWireBlockEntity"))
            be.triggerEvent(1,0);
    }
}

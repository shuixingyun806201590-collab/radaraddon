package field92probe.sight;

import com.yourname.radaraddon.network.NukeSpectaclePacket;
import com.yourname.radaraddon.network.WariumBlastFxPacket;
import field92probe.Continuity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Observe native client deliveries after radaraddon has handled them. */
@Mixin(targets="com.yourname.radaraddon.client.ClientPacketHooks",remap=false)
abstract class V3Packets {
    @Inject(method="nukeSpectacle",at=@At("RETURN"))
    private static void v3$spectacle(NukeSpectaclePacket msg,CallbackInfo ci) {
        Continuity.receive(msg);
    }

    @Inject(method="wariumBlastFx",at=@At("RETURN"))
    private static void v3$blast(WariumBlastFxPacket msg,CallbackInfo ci) {
        Continuity.receive(msg);
    }
}

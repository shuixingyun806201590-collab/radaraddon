package field92probe.sight;

import field92probe.Continuity;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=ClientPacketListener.class,remap=false)
abstract class FilmPackets {
    @Inject(method={"handleParticleEvent","m_7406_"},at=@At("RETURN"),require=0)
    private void v3$received(ClientboundLevelParticlesPacket event,CallbackInfo ci) {
        Continuity.receive(event);
    }
}

package hsebench.mixin;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(ClientPacketListener.class)
public abstract class ChunkArrival {
    @Inject(method="m_183388_",at=@At("RETURN"),remap=false,require=1)
    private void chunkArrived(ClientboundLevelChunkWithLightPacket packet,CallbackInfo ci){hsebench.ChunkWitness.arrivals++;}
}

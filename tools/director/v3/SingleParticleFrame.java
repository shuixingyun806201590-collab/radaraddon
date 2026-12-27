package field92probe.sight;

import com.yourname.radaraddon.bread.procedures.ShellRackExplodeFx;
import com.yourname.radaraddon.client.observer.ReplayMeshes;
import field92probe.Continuity;
import field92probe.SingleParticles;
import java.util.function.Consumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.world.level.Level;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets="com.yourname.radaraddon.client.director.DirectorFragments",remap=false)
abstract class SingleParticleFrame {
    @Shadow private double time;

    @Redirect(method="draw",at=@At(value="INVOKE",target="Lcom/yourname/radaraddon/bread/procedures/ShellRackExplodeFx;replay(Lnet/minecraft/world/level/Level;Ljava/lang/String;DDDLjava/util/function/Consumer;)V"))
    private void film$once(Level level,String detail,double x,double y,double z,Consumer<ClientboundLevelParticlesPacket> sink) {
        if(Continuity.delivered((int)time,detail,x,y,z))SingleParticles.duplicate();
        else ShellRackExplodeFx.replay(level,detail,x,y,z,sink);
    }

    // After the genuine debris proxy emitter and all cues, before ParticleEngine.render.
    @Inject(method="draw",at=@At("RETURN"))
    private void film$commit(RenderLevelStageEvent event,MultiBufferSource.BufferSource buffers,ReplayMeshes meshes,
                             boolean publish,CallbackInfo ci) {
        if(publish)SingleParticles.advance((int)time);
    }
}

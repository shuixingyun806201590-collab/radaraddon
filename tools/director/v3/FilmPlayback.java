package field92probe.sight;

import field92probe.Continuity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets="com.yourname.radaraddon.client.director.DirectorPlayback",remap=false)
abstract class FilmPlayback {
    @Shadow private double sourceTick;
    @Inject(method="render",at=@At(value="INVOKE",target="Lnet/minecraft/client/Minecraft;m_91087_()Lnet/minecraft/client/Minecraft;"),require=0)
    private void v3$state(RenderLevelStageEvent event,Vec3 camera,Entity proxy,@Coerce Object actor,CallbackInfo ci) {
        Continuity.pose(proxy,actor,sourceTick);
    }
    @Inject(method="draw",at=@At("HEAD"))
    private void v3$events(RenderLevelStageEvent event,boolean publish,CallbackInfo ci) {
        if(publish || field92probe.SingleParticles.active())Continuity.emit(sourceTick);
    }
    // The PNG queue can drain between draw() and endFrame(). The server is paused.
    // Publish by recorded tick even in that case. Both replay paths deduplicate by tick.
    @ModifyVariable(method="draw",at=@At("HEAD"),argsOnly=true,ordinal=0)
    private boolean film$advance(boolean publish){
        return publish || field92probe.SingleParticles.active();
    }
}

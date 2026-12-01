package hsebench.mixin;
import hsebench.CloudCpuCost;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(targets="me.jellysquid.mods.sodium.client.render.chunk.RenderSectionManager",remap=false)
public final class MixinChunkCpuCost {
 @Inject(method="updateChunks",at=@At("HEAD")) private void beforeUpdate(CallbackInfo c){CloudCpuCost.start(5);}
 @Inject(method="updateChunks",at=@At("RETURN")) private void afterUpdate(CallbackInfo c){CloudCpuCost.end(5);}
 @Inject(method="uploadChunks",at=@At("HEAD")) private void beforeUpload(CallbackInfo c){CloudCpuCost.start(6);}
 @Inject(method="uploadChunks",at=@At("RETURN")) private void afterUpload(CallbackInfo c){CloudCpuCost.end(6);}
 @Inject(method="processChunkBuildResults",at=@At("HEAD")) private void beforeProcess(CallbackInfo c){CloudCpuCost.start(7);}
 @Inject(method="processChunkBuildResults",at=@At("RETURN")) private void afterProcess(CallbackInfo c){CloudCpuCost.end(7);}
}

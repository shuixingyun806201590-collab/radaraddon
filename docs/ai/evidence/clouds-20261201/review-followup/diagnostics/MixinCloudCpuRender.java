package hsebench.mixin;
import hsebench.CloudCpuCost;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(targets="com.yourname.radaraddon.dhground.client.cloud.CumulusRenderer",remap=false)
public final class MixinCloudCpuRender {
 @Inject(method="copySceneDepth",at=@At("HEAD")) private static void beforeCopy(int f,CallbackInfo c){CloudCpuCost.start(2);}
 @Inject(method="copySceneDepth",at=@At("RETURN")) private static void afterCopy(int f,CallbackInfo c){CloudCpuCost.end(2);}
 @Inject(method="render",at=@At("HEAD")) private static void beforeRender(RenderLevelStageEvent e,CallbackInfo c){
  if(e.getStage()==RenderLevelStageEvent.Stage.AFTER_WEATHER)CloudCpuCost.start(3);
  else if(e.getStage()==RenderLevelStageEvent.Stage.AFTER_LEVEL)CloudCpuCost.start(4);
 }
 @Inject(method="render",at=@At("RETURN")) private static void afterRender(RenderLevelStageEvent e,CallbackInfo c){
  if(e.getStage()==RenderLevelStageEvent.Stage.AFTER_WEATHER)CloudCpuCost.end(3);
  else if(e.getStage()==RenderLevelStageEvent.Stage.AFTER_LEVEL)CloudCpuCost.end(4);
 }
}

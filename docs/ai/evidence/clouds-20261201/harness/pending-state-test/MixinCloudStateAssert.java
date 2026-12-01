package hsebench.mixin;
import hsebench.CloudStateAssert;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(targets="com.yourname.radaraddon.dhground.client.cloud.CumulusRenderer",remap=false)
public final class MixinCloudStateAssert {
    private static boolean relevant(RenderLevelStageEvent event){return event.getStage()==RenderLevelStageEvent.Stage.AFTER_WEATHER||event.getStage()==RenderLevelStageEvent.Stage.AFTER_LEVEL;}
    @Inject(method="render",at=@At("HEAD"),remap=false)
    private static void before(RenderLevelStageEvent event,CallbackInfo ci){if(relevant(event))CloudStateAssert.begin();}
    @Inject(method="render",at=@At("RETURN"),remap=false)
    private static void after(RenderLevelStageEvent event,CallbackInfo ci){if(relevant(event))CloudStateAssert.end();}
}

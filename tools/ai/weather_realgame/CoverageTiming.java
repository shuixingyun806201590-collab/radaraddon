package weathercost.mixin;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import raindiagnostic.WeatherCosts;
@Mixin(targets="com.yourname.radaraddon.dhground.client.DhGroundNearCoverage",remap=false)
public abstract class CoverageTiming {
 @Unique private static long weatherbench$start;
 @Unique private static boolean weatherbench$scan;
 @Inject(method="sample",at=@At("HEAD"),require=1,remap=false)
 private static void weatherbench$begin(Vec3 camera,CallbackInfoReturnable<Boolean> cir){weatherbench$start=System.nanoTime();weatherbench$scan=false;}
 @Inject(method="sample",at=@At(value="FIELD",target="Lcom/yourname/radaraddon/dhground/client/DhGroundNearCoverage;sampledFrame:J",opcode=179),require=1,remap=false)
 private static void weatherbench$scan(Vec3 camera,CallbackInfoReturnable<Boolean> cir){weatherbench$scan=true;}
 @Inject(method="sample",at=@At("RETURN"),require=1,remap=false)
 private static void weatherbench$end(Vec3 camera,CallbackInfoReturnable<Boolean> cir){WeatherCosts.record(System.nanoTime()-weatherbench$start,weatherbench$scan);}
}

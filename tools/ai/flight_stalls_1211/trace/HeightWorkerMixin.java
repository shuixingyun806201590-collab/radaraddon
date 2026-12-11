package flightperf.trace.mixin;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import flightperf.trace.FlightHeightTrace;
import com.yourname.radaraddon.munition.terrain.AmmoHeightJob;
import com.yourname.radaraddon.munition.terrain.AmmoHeightSample;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets="com.yourname.radaraddon.munition.terrain.AmmoHeightWorker",remap=false)
public abstract class HeightWorkerMixin {
    @WrapOperation(method="run()V",at=@At(value="INVOKE",target="Lcom/yourname/radaraddon/munition/terrain/AmmoHeightWorker;sample(Lcom/yourname/radaraddon/munition/terrain/AmmoHeightJob;)Lcom/yourname/radaraddon/munition/terrain/AmmoHeightSample;"),require=1,remap=false)
    private static AmmoHeightSample traceWork(AmmoHeightJob job,Operation<AmmoHeightSample> original){
        var work=FlightHeightTrace.beginWork(job);int outcome=-1;
        try{var result=original.call(job);outcome=result.maxHeight()==Integer.MIN_VALUE?0:1;return result;}finally{FlightHeightTrace.endWork(work,outcome);}
    }
}

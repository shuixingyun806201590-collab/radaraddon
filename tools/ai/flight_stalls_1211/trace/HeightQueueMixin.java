package flightperf.trace.mixin;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import flightperf.trace.FlightHeightTrace;
import java.util.concurrent.LinkedBlockingDeque;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets="com.yourname.radaraddon.munition.terrain.AmmoBaseHeightService",remap=false)
public abstract class HeightQueueMixin {
    @Inject(method="enqueue(Lnet/minecraft/server/level/ServerLevel;IIZZ)I",at=@At("RETURN"),require=1,remap=false)
    private static void traceEnqueue(CallbackInfoReturnable<Integer> result){FlightHeightTrace.enqueueResult(result.getReturnValueI());}
    @WrapOperation(method="enqueue(Lnet/minecraft/server/level/ServerLevel;IIZZ)I",at=@At(value="INVOKE",target="Ljava/util/concurrent/LinkedBlockingDeque;offerFirst(Ljava/lang/Object;)Z"),require=1,remap=false)
    private static boolean traceFirst(LinkedBlockingDeque<?> queue,Object job,Operation<Boolean> original){
        FlightHeightTrace.offering(job);boolean accepted=false;try{return accepted=original.call(queue,job);}finally{FlightHeightTrace.offered(job,accepted);}
    }
    @WrapOperation(method="enqueue(Lnet/minecraft/server/level/ServerLevel;IIZZ)I",at=@At(value="INVOKE",target="Ljava/util/concurrent/LinkedBlockingDeque;offerLast(Ljava/lang/Object;)Z"),require=1,remap=false)
    private static boolean traceLast(LinkedBlockingDeque<?> queue,Object job,Operation<Boolean> original){
        FlightHeightTrace.offering(job);boolean accepted=false;try{return accepted=original.call(queue,job);}finally{FlightHeightTrace.offered(job,accepted);}
    }
}

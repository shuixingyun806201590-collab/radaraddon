package flightperf.trace.mixin;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import flightperf.trace.FlightHeightTrace;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets="com.yourname.radaraddon.munition.terrain.AmmoTerrainProvider",remap=false)
public abstract class HeightProviderMixin {
    @WrapOperation(method="query(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;JZLjava/util/List;Z)Lcom/yourname/radaraddon/munition/terrain/TerrainResult;",at=@At(value="INVOKE",target="Lcom/yourname/radaraddon/munition/terrain/AmmoBaseHeightService;prefetch(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;)I"),require=1,remap=false)
    private static int traceRequest(ServerLevel level,Vec3 pos,Vec3 velocity,Operation<Integer> original){
        int source=FlightHeightTrace.querySource();double scale=FlightHeightTrace.mainScale(source);
        if(scale!=1.0)velocity=velocity.m_82490_(scale);
        var r=FlightHeightTrace.beginRequest(source,velocity.f_82479_,velocity.f_82481_);
        try{int result=original.call(level,pos,velocity);FlightHeightTrace.requestResult(r,result);return result;}finally{FlightHeightTrace.endRequest(r);}
    }
}

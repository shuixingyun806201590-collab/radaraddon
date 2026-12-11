package flightperf.trace.mixin;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import flightperf.trace.FlightHeightTrace;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.munition.terrain.TerrainResult;
import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets="com.yourname.radaraddon.campaign.CampaignCombat",remap=false)
public abstract class HeightCampaignMixin {
    @WrapOperation(method="step(Lnet/minecraft/server/level/ServerLevel;Lcom/yourname/radaraddon/campaign/CampaignSavedData;Lcom/yourname/radaraddon/campaign/CampaignShot;)V",at=@At(value="INVOKE",target="Lcom/yourname/radaraddon/munition/terrain/AmmoBaseHeightService;prefetch(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;)I"),require=1,remap=false)
    private static int traceExplicit(ServerLevel level,Vec3 pos,Vec3 velocity,Operation<Integer> original){
        var r=FlightHeightTrace.beginRequest(1,velocity.f_82479_,velocity.f_82481_);
        try{int result=original.call(level,pos,velocity);FlightHeightTrace.requestResult(r,result);return result;}finally{FlightHeightTrace.endRequest(r);}
    }
    @WrapOperation(method="step(Lnet/minecraft/server/level/ServerLevel;Lcom/yourname/radaraddon/campaign/CampaignSavedData;Lcom/yourname/radaraddon/campaign/CampaignShot;)V",at=@At(value="INVOKE",target="Lcom/yourname/radaraddon/munition/terrain/AmmoTerrainProvider;queryFlight(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;JZLjava/util/List;)Lcom/yourname/radaraddon/munition/terrain/TerrainResult;",ordinal=0),require=1,remap=false)
    private static TerrainResult traceMain(ServerLevel level,Vec3 from,Vec3 to,long skip,boolean approximate,List<?> ships,Operation<TerrainResult> original){
        boolean previous=FlightHeightTrace.enterMain();try{return original.call(level,from,to,skip,approximate,ships);}finally{FlightHeightTrace.exitMain(previous);}
    }
}

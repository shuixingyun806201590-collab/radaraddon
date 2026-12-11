package flightperf.trace.mixin;
import flightperf.trace.FlightPlanningGate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets="com.yourname.radaraddon.campaign.CampaignCityNoise",remap=false)
public abstract class PlanningCityMixin {
    @Inject(method="height(IILnet/minecraft/world/level/levelgen/Heightmap$Types;)I",at=@At("HEAD"),require=1,remap=false)
    private void planningWait(CallbackInfoReturnable<Integer> ci){FlightPlanningGate.before(1);}
}

package flightperf.trace.mixin;
import flightperf.trace.FlightPlanningGate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets="com.yourname.radaraddon.campaign.CampaignRoadNoise",remap=false)
public abstract class PlanningRoadMixin {
    @Inject(method="ensure()V",at=@At("HEAD"),require=1,remap=false)
    private void planningWait(CallbackInfo ci){FlightPlanningGate.before(0);}
}

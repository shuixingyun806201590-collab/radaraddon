package field92probe.sight;

import field92probe.V3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(targets="com.yourname.radaraddon.campaign.TrenchTest",remap=false)
abstract class TrenchSeed {
    @ModifyArg(method="run",at=@At(value="INVOKE",target="Lcom/yourname/radaraddon/campaign/TrenchField;edge(IIZIJ)Lcom/yourname/radaraddon/campaign/front/FrontEdge;"),index=4)
    private static long v3$recordedLayout(long seed){return V3.replay||field92probe.Pickup.front?1691678206951768091L:seed;}
}

package hsebench.mixin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.valkyrienskies.core.api.ships.PhysShip;

@Mixin(targets="com.yourname.radaraddon.vs2.VsCruiseInducer",remap=false)
abstract class CarrierPilot {
    @Inject(method="applyForces",at=@At("RETURN"),remap=false)
    private void control(PhysShip ship, CallbackInfo callback) {
        hsebench.Airframe.levelPilot(ship);
    }
}


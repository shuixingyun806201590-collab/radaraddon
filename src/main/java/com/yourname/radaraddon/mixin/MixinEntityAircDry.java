package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.airc.game.AircDry;
import it.unimi.dsi.fastutil.objects.Object2DoubleMap;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.fluids.FluidType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * AIRC-3: inside a ship's chamber the chamber's own water rules for an entity, not the world's: over its surface the entity is
 * dry though the cabin lies under the sea, under it the entity is in water though the world has air there (a flooded cabin
 * lifted out of the sea).
 *
 * Forge keeps what fluid an entity is in in two fields of its own (the vanilla ones are no longer written): the heights per
 * fluid type, filled by {@code updateFluidHeightAndDoFluidPushing(Predicate)} after its caller has emptied them, and the fluid
 * type at the eyes, set by {@code updateFluidOnEyes}. So for a body in a chamber the first is not run: the height of the
 * chamber's water over the entity's feet is put in instead (nothing, when the chamber's water does not reach them: not in
 * water, not swimming, not pushed); and after the second the eyes' fluid is set by the chamber's surface. Water blocks of the
 * ship itself (a tank on board) are Valkyrien Skies' business and are left as it found them. Side effect, known: in a
 * chamber the world's lava is not felt, and the world's currents do not push.
 */
@Mixin(value = Entity.class, priority = 900)
public abstract class MixinEntityAircDry {
	@Shadow(remap = false)
	private FluidType forgeFluidTypeOnEyes;
	@Shadow(remap = false)
	protected Object2DoubleMap<FluidType> forgeFluidTypeHeight;

	@Inject(method = "updateFluidHeightAndDoFluidPushing(Ljava/util/function/Predicate;)V", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private void radaraddon$aircBody(java.util.function.Predicate<?> shouldUpdate, CallbackInfo ci) {
		try {
			Entity self = (Entity) (Object) this;
			AircDry.hookSeen(1);
			double surface = AircDry.bodySurface(self);
			if (Double.isNaN(surface)) return;
			// What is in the table already is not the chamber's: Valkyrien Skies writes there, at the head of the caller, the
			// fluids it finds round the entity in nearby ships and in the world itself, and the world's sea stands where the
			// cabin is (seen with a real VS ship: a pig on the floor of a dry cabin under the waterline was "in water"). So the
			// table is emptied; only a fluid block of the ship itself where the entity is (a tank on board) is left as found.
			if (!this.forgeFluidTypeHeight.isEmpty() && !AircDry.shipFluidAt(self.level(), self.getX(), self.getY() + 0.1, self.getZ())
					&& !AircDry.shipFluidAt(self.level(), self.getX(), self.getY() + self.getBbHeight() * 0.5, self.getZ())) this.forgeFluidTypeHeight.clear();
			double depth = surface - self.getY();
			if (depth > 0) {
				FluidType water = ForgeMod.WATER_TYPE.get();
				// (no deeper than the game itself would say: the entity's height and the block over it)
				depth = Math.min(depth, self.getBbHeight() + 1.0);
				if (depth > this.forgeFluidTypeHeight.getDouble(water)) this.forgeFluidTypeHeight.put(water, depth);
			}
			ci.cancel();
		} catch (Throwable t) {
			// the air chambers must never break an entity's tick
			AircDry.hookFailed("body", t);
		}
	}

	@Inject(method = {"updateFluidOnEyes()V", "m_20323_()V"}, at = @At("TAIL"), remap = false, require = 0)
	private void radaraddon$aircEyes(CallbackInfo ci) {
		try {
			Entity self = (Entity) (Object) this;
			AircDry.hookSeen(2);
			double surface = AircDry.eyeSurface(self);
			if (Double.isNaN(surface)) return;
			FluidType empty = ForgeMod.EMPTY_TYPE.get();
			if (self.getEyeY() - 0.11111111F < surface) {
				if (this.forgeFluidTypeOnEyes == empty) this.forgeFluidTypeOnEyes = ForgeMod.WATER_TYPE.get();
			} else if (this.forgeFluidTypeOnEyes != empty && !AircDry.shipFluidAt(self.level(), self.getX(), self.getEyeY(), self.getZ())) this.forgeFluidTypeOnEyes = empty;
		} catch (Throwable t) {
			AircDry.hookFailed("eyes", t);
		}
	}
}

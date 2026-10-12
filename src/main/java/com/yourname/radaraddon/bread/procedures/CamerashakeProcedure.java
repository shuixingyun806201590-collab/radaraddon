package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.bread.network.MianbaosModernwarfareModVariables;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public class CamerashakeProcedure {

	@SubscribeEvent
	public static void computeCameraAngles(ViewportEvent.ComputeCameraAngles event) {
		Entity entity = event.getCamera().getEntity();
		if (entity == null) return;
		MianbaosModernwarfareModVariables.PlayerVariables vars = entity
				.getCapability(MianbaosModernwarfareModVariables.PLAYER_VARIABLES_CAPABILITY, null)
				.orElse(null);
		if (vars == null || !vars.camera_shake || vars.camera_shake_time <= 0) return;
		double time = vars.nuclear_camera_shake ? 80.0 : 20.0;
		double amp = vars.camera_shake_time / time;
		RandomSource rng = RandomSource.create();
		event.setYaw((float) (Minecraft.getInstance().gameRenderer.getMainCamera().getYRot()
				+ Mth.nextDouble(rng, -0.2, 0.2) * amp));
		event.setPitch((float) (Minecraft.getInstance().gameRenderer.getMainCamera().getXRot()
				+ Mth.nextDouble(rng, -0.2, 0.2) * amp));
		event.setRoll((float) (Mth.nextDouble(rng, -0.5, 0.5) * amp));
	}
}

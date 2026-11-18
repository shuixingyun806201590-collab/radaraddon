package com.yourname.radaraddon.limb.art;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonObject;
import net.minecraft.util.GsonHelper;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.model.geometry.IGeometryLoader;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * LIMB-4 (client): the {@code radaraddon:limb_hinge} model loader ({@code {"loader": "radaraddon:limb_hinge", "kind": "std", "size": n, "cell": c}}; the wide-angle joint: kind
 * {@code "wide"}, {@code "bend": "up"} for one placed to bend up; the leg's base: kind {@code "base"} (a fixed block);
 * written by tools/ai/limb/hinge_models.py). Reloads the hinge data with the models. Top-level class (mod bus).
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class LimbHingeLoader implements IGeometryLoader<LimbHingeGeometry> {
	@SubscribeEvent
	public static void register(ModelEvent.RegisterGeometryLoaders event) {
		event.register("limb_hinge", new LimbHingeLoader());
	}

	@Override
	public LimbHingeGeometry read(JsonObject json, JsonDeserializationContext context) {
		LimbHingeArt.reload();
		return new LimbHingeGeometry(GsonHelper.getAsString(json, "kind", "std"), GsonHelper.getAsInt(json, "size", 1), GsonHelper.getAsInt(json, "cell", 0),
				"up".equals(GsonHelper.getAsString(json, "bend", "down")));
	}
}

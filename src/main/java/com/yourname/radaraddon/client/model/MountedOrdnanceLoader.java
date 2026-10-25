package com.yourname.radaraddon.client.model;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.mojang.math.Transformation;
import java.util.ArrayList;
import net.minecraft.client.renderer.block.model.BlockElement;
import net.minecraft.util.GsonHelper;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.model.geometry.IGeometryLoader;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** The geometry parent intentionally inherits texture bindings from its item/block children. */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class MountedOrdnanceLoader implements IGeometryLoader<MountedOrdnanceGeometry> {
    @SubscribeEvent
    public static void register(ModelEvent.RegisterGeometryLoaders event) {
        event.register("mounted_ordnance", new MountedOrdnanceLoader());
    }

    @Override
    public MountedOrdnanceGeometry read(JsonObject json, JsonDeserializationContext context) {
        var elements = new ArrayList<BlockElement>();
        for (var element : GsonHelper.getAsJsonArray(json, "elements"))
            elements.add(context.deserialize(element, BlockElement.class));
        var transforms = new Transformation[elements.size()];
        for (var value : GsonHelper.getAsJsonArray(json, "scale_parts")) {
            var part = value.getAsJsonObject();
            Transformation transform = context.deserialize(part.get("transform"), Transformation.class);
            if (transform == null || !transform.getMatrix().isFinite())
                throw new JsonParseException("Non-finite mounted ordnance transform");
            for (var number : GsonHelper.getAsJsonArray(part, "elements")) {
                int index = number.getAsInt();
                if (index < 0 || index >= elements.size() || transforms[index] != null)
                    throw new JsonParseException("Invalid/overlapping mounted ordnance element: " + index);
                transforms[index] = transform;
            }
        }
        return new MountedOrdnanceGeometry(elements, transforms);
    }
}

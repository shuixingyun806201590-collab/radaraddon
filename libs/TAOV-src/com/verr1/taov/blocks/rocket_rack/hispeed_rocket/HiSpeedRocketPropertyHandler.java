package com.verr1.taov.blocks.rocket_rack.hispeed_rocket;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import rbasamoyai.createbigcannons.munitions.config.EntityPropertiesTypeHandler;
import rbasamoyai.createbigcannons.munitions.config.components.BallisticPropertiesComponent;

public class HiSpeedRocketPropertyHandler extends EntityPropertiesTypeHandler<HiSpeedRocketProperty> {
   public static final HiSpeedRocketProperty DEFAULT = new HiSpeedRocketProperty(
      new BallisticPropertiesComponent(-0.01, 0.005, false, 1.0F, 1.0F, 1.0F, 0.0F), 120, 0.2F, 1.0F
   );

   protected HiSpeedRocketProperty parseJson(ResourceLocation loc, JsonObject obj) throws JsonParseException {
      String id = loc.toString();
      BallisticPropertiesComponent ballistics = BallisticPropertiesComponent.fromJson(id, obj);
      float explosive = Math.max(0.1F, (Float)getOrWarn(obj, "explosive_power", id, DEFAULT.explosion(), JsonElement::getAsFloat));
      float accel = Math.max(0.01F, (Float)getOrWarn(obj, "accel", id, DEFAULT.accel(), JsonElement::getAsFloat));
      int thrustTime = Math.max(1, (Integer)getOrWarn(obj, "thrust_time", id, DEFAULT.thrustTime(), JsonElement::getAsInt));
      return new HiSpeedRocketProperty(ballistics, thrustTime, accel, explosive);
   }

   protected HiSpeedRocketProperty readPropertiesFromNetwork(EntityType<?> entityType, FriendlyByteBuf buf) {
      BallisticPropertiesComponent ballistic = BallisticPropertiesComponent.fromNetwork(buf);
      int thrustTime = buf.readInt();
      float accel = buf.readFloat();
      float explosion = buf.readFloat();
      return new HiSpeedRocketProperty(ballistic, thrustTime, accel, explosion);
   }

   protected void writePropertiesToNetwork(HiSpeedRocketProperty property, FriendlyByteBuf buf) {
      property.ballistic().toNetwork(buf);
      buf.writeInt(property.thrustTime());
      buf.writeFloat(property.accel());
      buf.writeFloat(property.explosion());
   }

   protected HiSpeedRocketProperty getNoPropertiesValue() {
      return DEFAULT;
   }
}

package com.verr1.taov.blocks.rocket_rack.hellfire;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import rbasamoyai.createbigcannons.munitions.config.EntityPropertiesTypeHandler;
import rbasamoyai.createbigcannons.munitions.config.components.BallisticPropertiesComponent;

public class HellFirePropertyHandler extends EntityPropertiesTypeHandler<HellFireProperty> {
   public static final HellFireProperty DEFAULT = new HellFireProperty(BallisticPropertiesComponent.DEFAULT, 50, 1.0F, 0.06F, 200, 1.0F);

   protected HellFireProperty parseJson(ResourceLocation loc, JsonObject obj) throws JsonParseException {
      String id = loc.toString();
      BallisticPropertiesComponent ballistics = BallisticPropertiesComponent.fromJson(id, obj);
      float explosive = Math.max(0.1F, (Float)getOrWarn(obj, "explosive_power", id, DEFAULT.explosion(), JsonElement::getAsFloat));
      float maxPivot = Math.max(0.1F, (Float)getOrWarn(obj, "max_pivot", id, DEFAULT.maxPivot(), JsonElement::getAsFloat));
      int lifetime = Math.max(20, (Integer)getOrWarn(obj, "lifetime", id, DEFAULT.lifeTime(), JsonElement::getAsInt));
      int thrustTime = Math.max(1, (Integer)getOrWarn(obj, "thrust_time", id, DEFAULT.thrustTime(), JsonElement::getAsInt));
      float accel = Math.max(0.01F, (Float)getOrWarn(obj, "accel", id, DEFAULT.accel(), JsonElement::getAsFloat));
      return new HellFireProperty(ballistics, thrustTime, maxPivot, accel, lifetime, explosive);
   }

   protected HellFireProperty readPropertiesFromNetwork(EntityType<?> entityType, FriendlyByteBuf buf) {
      BallisticPropertiesComponent ballistic = BallisticPropertiesComponent.fromNetwork(buf);
      int thrustTime = buf.readInt();
      float maxPivot = buf.readFloat();
      float accel = buf.readFloat();
      int lifeTime = buf.readInt();
      float explosion = buf.readFloat();
      return new HellFireProperty(ballistic, thrustTime, maxPivot, accel, lifeTime, explosion);
   }

   protected void writePropertiesToNetwork(HellFireProperty property, FriendlyByteBuf buf) {
      property.ballistic().toNetwork(buf);
      buf.writeInt(property.thrustTime());
      buf.writeFloat(property.maxPivot());
      buf.writeFloat(property.accel());
      buf.writeInt(property.lifeTime());
      buf.writeFloat(property.explosion());
   }

   protected HellFireProperty getNoPropertiesValue() {
      return DEFAULT;
   }
}

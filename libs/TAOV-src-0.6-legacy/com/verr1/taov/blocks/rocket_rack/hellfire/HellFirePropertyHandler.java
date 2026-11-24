package com.verr1.taov.blocks.rocket_rack.hellfire;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.entity.EntityType;
import rbasamoyai.createbigcannons.munitions.config.EntityPropertiesTypeHandler;
import rbasamoyai.createbigcannons.munitions.config.components.BallisticPropertiesComponent;

public class HellFirePropertyHandler extends EntityPropertiesTypeHandler<HellFireProperty> {
   public static final HellFireProperty DEFAULT = new HellFireProperty(BallisticPropertiesComponent.DEFAULT, 50, 1.0F, 7.0F, 200, 1.0F);

   protected HellFireProperty parseJson(ResourceLocation loc, JsonObject obj) throws JsonParseException {
      String id = loc.toString();
      BallisticPropertiesComponent ballistics = BallisticPropertiesComponent.fromJson(id, obj);
      float explosive = Math.max(10.0F, (Float)getOrWarn(obj, "explosive_power", id, 1.0F, JsonElement::getAsFloat));
      float maxPivot = Math.max(5.0F, (Float)getOrWarn(obj, "max_pivot", id, 1.0F, JsonElement::getAsFloat));
      int lifetime = Math.max(400, (Integer)getOrWarn(obj, "lifetime", id, 200, JsonElement::getAsInt));
      int thrustTime = Math.max(200, (Integer)getOrWarn(obj, "thrust_time", id, 50, JsonElement::getAsInt));
      float steadyStateVel = Math.max(0.0F, GsonHelper.m_13820_(obj, "steady_state_vel", 7.0F));
      return new HellFireProperty(ballistics, thrustTime, maxPivot, steadyStateVel, lifetime, explosive);
   }

   protected HellFireProperty readPropertiesFromNetwork(EntityType<?> entityType, FriendlyByteBuf buf) {
      BallisticPropertiesComponent ballistic = BallisticPropertiesComponent.fromNetwork(buf);
      int thrustTime = buf.readInt();
      float maxPivot = buf.readFloat();
      float steadyVel = buf.readFloat();
      int lifeTime = buf.readInt();
      float explosion = buf.readFloat();
      return new HellFireProperty(ballistic, thrustTime, maxPivot, steadyVel, lifeTime, explosion);
   }

   protected void writePropertiesToNetwork(HellFireProperty property, FriendlyByteBuf buf) {
      property.ballistic().toNetwork(buf);
      buf.writeInt(property.thrustTime());
      buf.writeFloat(property.maxPivot());
      buf.writeFloat(property.steadyVel());
      buf.writeInt(property.lifeTime());
      buf.writeFloat(property.explosion());
   }

   protected HellFireProperty getNoPropertiesValue() {
      return DEFAULT;
   }
}

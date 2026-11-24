package com.verr1.taov.blocks.rocket_rack.tau;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.entity.EntityType;
import rbasamoyai.createbigcannons.munitions.config.EntityPropertiesTypeHandler;
import rbasamoyai.createbigcannons.munitions.config.components.BallisticPropertiesComponent;

public class TauPropertyHandler extends EntityPropertiesTypeHandler<TauProperty> {
   public static final TauProperty DEFAULT = new TauProperty(BallisticPropertiesComponent.DEFAULT, 50, 1.0F, 7.0F, 200, 1.0F);

   protected TauProperty parseJson(ResourceLocation loc, JsonObject obj) throws JsonParseException {
      String id = loc.toString();
      BallisticPropertiesComponent ballistics = BallisticPropertiesComponent.fromJson(id, obj);
      float explosive = Math.max(0.1F, (Float)getOrWarn(obj, "explosive_power", id, DEFAULT.explosion(), JsonElement::getAsFloat));
      float maxPivot = Math.max(0.1F, (Float)getOrWarn(obj, "max_pivot", id, DEFAULT.maxPivot(), JsonElement::getAsFloat));
      int lifetime = Math.max(20, (Integer)getOrWarn(obj, "lifetime", id, DEFAULT.lifeTime(), JsonElement::getAsInt));
      int thrustTime = Math.max(1, (Integer)getOrWarn(obj, "thrust_time", id, DEFAULT.thrustTime(), JsonElement::getAsInt));
      float steadyStateVel = Math.max(0.0F, GsonHelper.m_13820_(obj, "steady_state_vel", DEFAULT.steadyVel()));
      return new TauProperty(ballistics, thrustTime, maxPivot, steadyStateVel, lifetime, explosive);
   }

   protected TauProperty readPropertiesFromNetwork(EntityType<?> entityType, FriendlyByteBuf buf) {
      BallisticPropertiesComponent ballistic = BallisticPropertiesComponent.fromNetwork(buf);
      int thrustTime = buf.readInt();
      float maxPivot = buf.readFloat();
      float steadyVel = buf.readFloat();
      int lifeTime = buf.readInt();
      float explosion = buf.readFloat();
      return new TauProperty(ballistic, thrustTime, maxPivot, steadyVel, lifeTime, explosion);
   }

   protected void writePropertiesToNetwork(TauProperty property, FriendlyByteBuf buf) {
      property.ballistic().toNetwork(buf);
      buf.writeInt(property.thrustTime());
      buf.writeFloat(property.maxPivot());
      buf.writeFloat(property.steadyVel());
      buf.writeInt(property.lifeTime());
      buf.writeFloat(property.explosion());
   }

   protected TauProperty getNoPropertiesValue() {
      return DEFAULT;
   }
}

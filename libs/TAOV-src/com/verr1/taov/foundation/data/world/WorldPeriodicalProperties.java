package com.verr1.taov.foundation.data.world;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.util.TaovMathUtils;
import com.verr1.taov.util.TaovTradeUtils;
import net.minecraft.nbt.CompoundTag;

public class WorldPeriodicalProperties {
   public static final Serializer<WorldPeriodicalProperties> SER = SerializeUtils.of(
      WorldPeriodicalProperties::serialize, WorldPeriodicalProperties::deserialize
   );
   public double abundance;
   public double worldTension;
   public double tradeProsperity;

   public WorldPeriodicalProperties(double abundance, double worldTension, double tradeProsperity) {
      this.abundance = abundance;
      this.worldTension = worldTension;
      this.tradeProsperity = tradeProsperity;
   }

   public CompoundTag serialize() {
      return CompoundTagBuilder.create()
         .withCompound("abundance", SerializeUtils.DOUBLE.serialize(this.abundance))
         .withCompound("worldTension", SerializeUtils.DOUBLE.serialize(this.worldTension))
         .withCompound("tradeProsperity", SerializeUtils.DOUBLE.serialize(this.tradeProsperity))
         .build();
   }

   public static WorldPeriodicalProperties deserialize(CompoundTag tag) {
      return new WorldPeriodicalProperties(
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("abundance")),
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("worldTension")),
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("tradeProsperity"))
      );
   }

   public static WorldPeriodicalProperties getDefault() {
      return new WorldPeriodicalProperties(1.0, 1.0, 1.0);
   }

   public void updateValues() {
      this.abundance = TaovMathUtils.saturateDouble(
         TaovMathUtils.updateValueWithInfluence(this.abundance, 0.6, this.abundance + 0.1, this.abundance - 0.1, 1.0), 1.4, 0.6
      );
      this.worldTension = TaovMathUtils.saturateDouble(
         TaovMathUtils.updateValueWithInfluence(this.worldTension, 0.9, this.worldTension + 0.1, this.worldTension - 0.1, 1.0), 1.4, 0.6
      );
      this.tradeProsperity = TaovMathUtils.saturateDouble(
         TaovMathUtils.updateValueWithInfluence(this.tradeProsperity, 0.7, this.tradeProsperity + 0.1, this.tradeProsperity - 0.1, 1.0), 1.4, 0.6
      );
   }

   public double priceModifier() {
      return Math.sqrt(this.worldTension / TaovTradeUtils.getPriceCoef(this.tradeProsperity));
   }

   public void limitAll() {
      this.abundance = TaovMathUtils.saturateDouble(this.abundance, 1.4, 0.6);
      this.worldTension = TaovMathUtils.saturateDouble(this.worldTension, 1.4, 0.6);
      this.tradeProsperity = TaovMathUtils.saturateDouble(this.tradeProsperity, 1.4, 0.6);
   }
}

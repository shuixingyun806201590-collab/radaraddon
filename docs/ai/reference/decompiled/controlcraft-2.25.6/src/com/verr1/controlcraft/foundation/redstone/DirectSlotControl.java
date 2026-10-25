package com.verr1.controlcraft.foundation.redstone;

import com.simibubi.create.foundation.utility.Couple;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.foundation.data.NumericField;
import com.verr1.controlcraft.foundation.data.field.ExposedFieldWrapper;
import com.verr1.controlcraft.foundation.type.descriptive.SlotDirection;
import com.verr1.controlcraft.foundation.type.descriptive.SlotType;
import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import net.minecraft.nbt.CompoundTag;

public class DirectSlotControl {
   public static ExposedFieldWrapper EMPTY = new ExposedFieldWrapper(NumericField.EMPTY, SlotType.NONE);
   public Couple<Double> min_max = Couple.create(0.0, 1.0);
   public Couple<Double> suggestedMinMax = Couple.create(0.0, 1.0);
   public SlotDirection direction = SlotDirection.NONE;
   private double latestRatio = 0.0;
   private SlotType type;

   public double valueOf(double ratio) {
      double min = (Double)this.min_max.get(true);
      double max = (Double)this.min_max.get(false);
      return min + (max - min) * ratio;
   }

   public double latest() {
      return this.latestRatio;
   }

   public double latestValue() {
      return this.valueOf(this.latest());
   }

   public void store(double ratio) {
      this.latestRatio = ratio;
   }

   public SlotType type() {
      return this.type;
   }

   public DirectSlotControl(SlotType type) {
      this.type = type;
   }

   public DirectSlotControl suggest(Couple<Double> mm, boolean isBoolean) {
      if (isBoolean) {
         return this;
      } else {
         this.min_max = mm;
         this.suggestedMinMax = mm;
         return this;
      }
   }

   public CompoundTag serialize() {
      return CompoundTagBuilder.create()
         .withCompound("min", SerializeUtils.DOUBLE.serialize((Double)this.min_max.get(true)))
         .withCompound("max", SerializeUtils.DOUBLE.serialize((Double)this.min_max.get(false)))
         .withCompound("type", SerializeUtils.ofEnum(SlotType.class).serialize(this.type))
         .withCompound("direction", SerializeUtils.ofEnum(SlotDirection.class).serialize(this.direction))
         .build();
   }

   public void deserialize(CompoundTag tag) {
      if (!tag.m_128456_()) {
         try {
            this.type = SerializeUtils.ofEnum(SlotType.class).deserialize(tag.m_128469_("type"));
            this.direction = SerializeUtils.ofEnum(SlotDirection.class).deserialize(tag.m_128469_("direction"));
            this.min_max = this.type.isBoolean()
               ? Couple.create(0.0, 1.0)
               : Couple.create(SerializeUtils.DOUBLE.deserialize(tag.m_128469_("min")), SerializeUtils.DOUBLE.deserialize(tag.m_128469_("max")));
         } catch (Exception var3) {
            ControlCraft.LOGGER.info("Some Slot didn't get properly deserialized");
         }
      }
   }

   public void reset() {
      this.direction = SlotDirection.NONE;
      if (!this.type.isBoolean()) {
         this.min_max = Couple.create((Double)this.suggestedMinMax.get(true), (Double)this.suggestedMinMax.get(false));
      }
   }
}

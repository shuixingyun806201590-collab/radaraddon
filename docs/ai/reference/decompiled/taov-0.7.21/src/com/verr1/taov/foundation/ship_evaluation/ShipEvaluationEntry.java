package com.verr1.taov.foundation.ship_evaluation;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.util.TaovSerializers;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

public class ShipEvaluationEntry {
   public static final Serializer<ShipEvaluationEntry> SER = SerializeUtils.of(ShipEvaluationEntry::serialize, ShipEvaluationEntry::deserialize);
   public double totalMass;
   public double totalToughness;
   public double totalBlastResistance;
   public double firePowerPotential;
   public double mobility;
   public double shipPower;
   public double cannonMounts;
   public double mechanismPoints;
   public Vec3 size;
   public double airBlock;

   public ShipEvaluationEntry(
      double totalMass,
      double totalToughness,
      double totalBlastResistance,
      double firePowerPotential,
      double mobility,
      double shipPower,
      double cannonMounts,
      double mechanismPoints,
      Vec3 size,
      double airBlock
   ) {
      this.totalMass = totalMass;
      this.totalToughness = totalToughness;
      this.totalBlastResistance = totalBlastResistance;
      this.firePowerPotential = firePowerPotential;
      this.mobility = mobility;
      this.shipPower = shipPower;
      this.cannonMounts = cannonMounts;
      this.mechanismPoints = mechanismPoints;
      this.size = size;
      this.airBlock = airBlock;
   }

   public CompoundTag serialize() {
      return CompoundTagBuilder.create()
         .withCompound("totalMass", SerializeUtils.DOUBLE.serialize(this.totalMass))
         .withCompound("totalToughness", SerializeUtils.DOUBLE.serialize(this.totalToughness))
         .withCompound("totalBlastResistance", SerializeUtils.DOUBLE.serialize(this.totalBlastResistance))
         .withCompound("firePowerPotential", SerializeUtils.DOUBLE.serialize(this.firePowerPotential))
         .withCompound("mobility", SerializeUtils.DOUBLE.serialize(this.mobility))
         .withCompound("shipPower", SerializeUtils.DOUBLE.serialize(this.shipPower))
         .withCompound("cannonMounts", SerializeUtils.DOUBLE.serialize(this.cannonMounts))
         .withCompound("mechanismPoints", SerializeUtils.DOUBLE.serialize(this.mechanismPoints))
         .withCompound("size", TaovSerializers.VEC3.serialize(this.size))
         .withCompound("airBlock", SerializeUtils.DOUBLE.serialize(this.airBlock))
         .build();
   }

   public static ShipEvaluationEntry deserialize(CompoundTag tag) {
      return new ShipEvaluationEntry(
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("totalMass")),
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("totalToughness")),
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("totalBlastResistance")),
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("firePowerPotential")),
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("mobility")),
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("shipPower")),
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("cannonMounts")),
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("mechanismPoints")),
         (Vec3)TaovSerializers.VEC3.deserialize(tag.m_128469_("size")),
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("airBlock"))
      );
   }

   public static ShipEvaluationEntry getDefault() {
      return new ShipEvaluationEntry(1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, new Vec3(1.0, 1.0, 1.0), 1.0);
   }
}

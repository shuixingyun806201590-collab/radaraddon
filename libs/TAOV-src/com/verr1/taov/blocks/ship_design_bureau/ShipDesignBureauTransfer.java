package com.verr1.taov.blocks.ship_design_bureau;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.foundation.data.islands.buildings.BuildingData;
import com.verr1.taov.foundation.data.islands.buildings.ShipdockBuildingData;
import java.util.List;
import net.minecraft.nbt.CompoundTag;

public record ShipDesignBureauTransfer(List<BuildingData> shipdock, String name1, String name2) {
   public static final Serializer<ShipDesignBureauTransfer> SER = SerializeUtils.of(ShipDesignBureauTransfer::serialize, ShipDesignBureauTransfer::deserialize);

   public CompoundTag serialize() {
      return CompoundTagBuilder.create()
         .withCompound("shipdock", SerializeUtils.ofList(ShipdockBuildingData.SER).serialize(this.shipdock()))
         .withCompound("name1", SerializeUtils.STRING.serialize(this.name1()))
         .withCompound("name2", SerializeUtils.STRING.serialize(this.name2()))
         .build();
   }

   public static ShipDesignBureauTransfer deserialize(CompoundTag tag) {
      return new ShipDesignBureauTransfer(
         (List<BuildingData>)SerializeUtils.ofList(ShipdockBuildingData.SER).deserialize(tag.m_128469_("shipdock")),
         (String)SerializeUtils.STRING.deserialize(tag.m_128469_("name1")),
         (String)SerializeUtils.STRING.deserialize(tag.m_128469_("name2"))
      );
   }
}

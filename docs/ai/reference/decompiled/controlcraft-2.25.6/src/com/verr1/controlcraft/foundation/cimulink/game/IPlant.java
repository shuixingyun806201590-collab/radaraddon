package com.verr1.controlcraft.foundation.cimulink.game;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.NotNull;

public interface IPlant extends PlantMetadataProvider {
   @NotNull
   NamedComponent plant();

   @Override
   default ResourceLocation plantType() {
      return this instanceof BlockEntity blockEntity
         ? Optional.ofNullable(ForgeRegistries.BLOCK_ENTITY_TYPES.getKey(blockEntity.m_58903_())).orElseGet(() -> ControlCraft.asResource("unknown"))
         : PlantMetadataProvider.super.plantType();
   }

   @Override
   default Map<String, Object> plantMetadata() {
      if (this instanceof BlockEntity blockEntity) {
         HashMap metadata = new HashMap();
         Optional.ofNullable(ForgeRegistries.BLOCKS.getKey(blockEntity.m_58900_().m_60734_())).ifPresent(key -> metadata.put("block", key.toString()));
         Optional.ofNullable(ForgeRegistries.BLOCK_ENTITY_TYPES.getKey(blockEntity.m_58903_())).ifPresent(key -> metadata.put("blockEntity", key.toString()));
         BlockState state = blockEntity.m_58900_();
         Direction direction = null;
         if (state.m_61138_(BlockStateProperties.f_61372_)) {
            direction = (Direction)state.m_61143_(BlockStateProperties.f_61372_);
         } else if (state.m_61138_(BlockStateProperties.f_61374_)) {
            direction = (Direction)state.m_61143_(BlockStateProperties.f_61374_);
         }

         if (direction != null) {
            metadata.put("direction", direction.m_122433_());
            metadata.put("axis", direction.m_122434_().m_122477_());
         } else if (state.m_61138_(BlockStateProperties.f_61365_)) {
            metadata.put("axis", ((Axis)state.m_61143_(BlockStateProperties.f_61365_)).m_122477_());
         }

         return Map.copyOf(metadata);
      } else {
         return PlantMetadataProvider.super.plantMetadata();
      }
   }

   default String getName() {
      return this.plant().name();
   }

   default void setName(String name) {
      this.plant().withName(name);
   }
}

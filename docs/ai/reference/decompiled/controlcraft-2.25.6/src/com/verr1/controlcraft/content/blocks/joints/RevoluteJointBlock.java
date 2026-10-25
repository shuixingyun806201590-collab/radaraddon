package com.verr1.controlcraft.content.blocks.joints;

import com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import com.simibubi.create.foundation.data.BlockStateGen;
import com.tterrag.registrate.providers.DataGenContext;
import com.tterrag.registrate.providers.RegistrateBlockstateProvider;
import com.tterrag.registrate.util.nullness.NonNullBiConsumer;
import com.tterrag.registrate.util.nullness.NonNullBiFunction;
import com.verr1.controlcraft.foundation.type.JointLevel;
import com.verr1.controlcraft.registry.ControlCraftBlockEntities;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraftforge.client.model.generators.ModelFile;

public class RevoluteJointBlock extends AbstractJointBlock implements IBE<RevoluteJointBlockEntity> {
   public static final String ID = "revolute_joint";

   public RevoluteJointBlock(Properties properties) {
      super(properties);
   }

   @Override
   protected void m_7926_(Builder<Block, BlockState> builder) {
      super.m_7926_(builder);
      builder.m_61104_(new Property[]{FLIPPED});
   }

   public Class<RevoluteJointBlockEntity> getBlockEntityClass() {
      return RevoluteJointBlockEntity.class;
   }

   public BlockEntityType<? extends RevoluteJointBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends RevoluteJointBlockEntity>)ControlCraftBlockEntities.REVOLUTE_JOINT_BLOCKENTITY.get();
   }

   public static class RevoluteJointDataGenerator {
      public static <T extends DirectionalAxisKineticBlock> NonNullBiConsumer<DataGenContext<Block, T>, RegistrateBlockstateProvider> generate() {
         return (c, p) -> BlockStateGen.directionalAxisBlock(c, p, getModelFunc(c, p));
      }

      public static <T extends Block> NonNullBiFunction<BlockState, Boolean, ModelFile> getModelFunc(
         DataGenContext<Block, T> context, RegistrateBlockstateProvider prov
      ) {
         return (blockState, isVertical) -> {
            String levelName = ((JointLevel)blockState.m_61143_(AbstractJointBlock.LEVEL)).name().toLowerCase();
            String vertical = isVertical ? "_vertical" : "_horizontal";
            String name = context.getName();
            return prov.models().getExistingFile(prov.modLoc("block/" + name + "/" + levelName + vertical));
         };
      }
   }
}

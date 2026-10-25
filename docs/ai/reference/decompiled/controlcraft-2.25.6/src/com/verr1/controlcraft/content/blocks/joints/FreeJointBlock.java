package com.verr1.controlcraft.content.blocks.joints;

import com.simibubi.create.foundation.block.IBE;
import com.tterrag.registrate.providers.DataGenContext;
import com.tterrag.registrate.providers.RegistrateBlockstateProvider;
import com.tterrag.registrate.util.nullness.NonNullBiConsumer;
import com.verr1.controlcraft.foundation.type.JointLevel;
import com.verr1.controlcraft.registry.ControlCraftBlockEntities;
import java.util.function.Function;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraftforge.client.model.generators.ModelFile;

public class FreeJointBlock extends AbstractJointBlock implements IBE<FreeJointBlockEntity> {
   public static final String ID = "sphere_hinge";

   public FreeJointBlock(Properties properties) {
      super(properties);
   }

   public Class<FreeJointBlockEntity> getBlockEntityClass() {
      return FreeJointBlockEntity.class;
   }

   public BlockEntityType<? extends FreeJointBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends FreeJointBlockEntity>)ControlCraftBlockEntities.SPHERE_HINGE_BLOCKENTITY.get();
   }

   public static class DirectionalAdjustableHingeDataGenerator {
      public static <T extends Block> NonNullBiConsumer<DataGenContext<Block, T>, RegistrateBlockstateProvider> generate() {
         return (c, p) -> p.directionalBlock((Block)c.get(), getModelFunc(c, p));
      }

      public static <T extends Block> Function<BlockState, ModelFile> getModelFunc(DataGenContext<Block, T> context, RegistrateBlockstateProvider prov) {
         return blockState -> {
            String levelName = ((JointLevel)blockState.m_61143_(AbstractJointBlock.LEVEL)).name().toLowerCase();
            String name = context.getName();
            return prov.models().getExistingFile(prov.modLoc("block/" + name + "/" + levelName));
         };
      }
   }
}

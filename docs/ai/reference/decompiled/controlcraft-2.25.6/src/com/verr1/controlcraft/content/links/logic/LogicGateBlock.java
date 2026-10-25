package com.verr1.controlcraft.content.links.logic;

import com.simibubi.create.foundation.gui.ScreenOpener;
import com.tterrag.registrate.providers.DataGenContext;
import com.tterrag.registrate.providers.RegistrateBlockstateProvider;
import com.tterrag.registrate.util.nullness.NonNullBiConsumer;
import com.verr1.controlcraft.content.gui.factory.CimulinkUIFactory;
import com.verr1.controlcraft.content.links.CimulinkBlock;
import com.verr1.controlcraft.foundation.cimulink.game.port.types.GateTypes;
import com.verr1.controlcraft.registry.CimulinkBlockEntities;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.model.generators.ModelFile;

public class LogicGateBlock extends CimulinkBlock<LogicGateBlockEntity> {
   public static final String ID = "logic_gates";
   public static final EnumProperty<GateTypes> TYPE = EnumProperty.m_61587_("gate_type", GateTypes.class);

   public LogicGateBlock(Properties properties) {
      super(properties);
   }

   public Class<LogicGateBlockEntity> getBlockEntityClass() {
      return LogicGateBlockEntity.class;
   }

   @Override
   public void m_7926_(Builder<Block, BlockState> builder) {
      builder.m_61104_(new Property[]{TYPE});
      super.m_7926_(builder);
   }

   @OnlyIn(Dist.CLIENT)
   @Override
   public void displayScreen(BlockPos p) {
      ScreenOpener.open(CimulinkUIFactory.createGateScreen(p));
   }

   public BlockEntityType<? extends LogicGateBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends LogicGateBlockEntity>)CimulinkBlockEntities.LOGIC_GATE_BLOCKENTITY.get();
   }

   public static class GateDataGenerator {
      public static <T extends DirectionalBlock> NonNullBiConsumer<DataGenContext<Block, T>, RegistrateBlockstateProvider> generate() {
         return (c, p) -> p.directionalBlock((Block)c.get(), modelFunc(c, p));
      }

      private static <T extends DirectionalBlock> Function<BlockState, ModelFile> modelFunc(DataGenContext<Block, T> c, RegistrateBlockstateProvider p) {
         return state -> {
            GateTypes type = (GateTypes)state.m_61143_(LogicGateBlock.TYPE);
            String name = c.getName();
            String fileName = type.m_7912_();
            return p.models().getExistingFile(p.modLoc("block/" + name + "/" + fileName));
         };
      }
   }
}

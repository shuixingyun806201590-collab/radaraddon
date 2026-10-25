/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.gui.ScreenOpener
 *  com.tterrag.registrate.providers.DataGenContext
 *  com.tterrag.registrate.providers.RegistrateBlockstateProvider
 *  com.tterrag.registrate.util.nullness.NonNullBiConsumer
 *  net.minecraft.client.gui.screens.Screen
 *  net.minecraft.core.BlockPos
 *  net.minecraft.world.level.block.Block
 *  net.minecraft.world.level.block.DirectionalBlock
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockBehaviour$Properties
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraft.world.level.block.state.StateDefinition$Builder
 *  net.minecraft.world.level.block.state.properties.BooleanProperty
 *  net.minecraft.world.level.block.state.properties.Property
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.api.distmarker.OnlyIn
 *  net.minecraftforge.client.model.generators.ModelFile
 */
package com.verr1.controlcraft.content.links.logic;

import com.simibubi.create.foundation.gui.ScreenOpener;
import com.tterrag.registrate.providers.DataGenContext;
import com.tterrag.registrate.providers.RegistrateBlockstateProvider;
import com.tterrag.registrate.util.nullness.NonNullBiConsumer;
import com.verr1.controlcraft.content.gui.factory.CimulinkUIFactory;
import com.verr1.controlcraft.content.links.CimulinkBlock;
import com.verr1.controlcraft.content.links.logic.FlexibleGateBlockEntity;
import com.verr1.controlcraft.registry.CimulinkBlockEntities;
import java.util.function.Function;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.model.generators.ModelFile;

public class FlexibleGateBlock
extends CimulinkBlock<FlexibleGateBlockEntity> {
    public static final String ID = "flexible_gate";
    public static BooleanProperty IS_AND = BooleanProperty.m_61465_((String)"is_and");

    public FlexibleGateBlock(BlockBehaviour.Properties p) {
        super(p);
    }

    @Override
    @OnlyIn(value=Dist.CLIENT)
    public void displayScreen(BlockPos p) {
        ScreenOpener.open((Screen)CimulinkUIFactory.createFlexibleGateScreen(p));
    }

    public Class<FlexibleGateBlockEntity> getBlockEntityClass() {
        return FlexibleGateBlockEntity.class;
    }

    @Override
    public void m_7926_(StateDefinition.Builder<Block, BlockState> builder2) {
        builder2.m_61104_(new Property[]{IS_AND});
        super.m_7926_(builder2);
    }

    public BlockEntityType<? extends FlexibleGateBlockEntity> getBlockEntityType() {
        return (BlockEntityType)CimulinkBlockEntities.FLEXIBLE_GATE_BLOCKENTITY.get();
    }

    public static class GateDataGenerator {
        public static <T extends DirectionalBlock> NonNullBiConsumer<DataGenContext<Block, T>, RegistrateBlockstateProvider> generate() {
            return (c, p) -> p.directionalBlock((Block)c.get(), GateDataGenerator.modelFunc(c, p));
        }

        private static <T extends DirectionalBlock> Function<BlockState, ModelFile> modelFunc(DataGenContext<Block, T> c, RegistrateBlockstateProvider p) {
            return state -> {
                boolean type = (Boolean)state.m_61143_((Property)IS_AND);
                String name = c.getName();
                String fileName = type ? "and" : "or";
                return p.models().getExistingFile(p.modLoc("block/" + name + "/" + fileName));
            };
        }
    }
}


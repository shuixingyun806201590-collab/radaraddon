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
 *  net.minecraft.world.level.block.state.properties.EnumProperty
 *  net.minecraft.world.level.block.state.properties.Property
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.api.distmarker.OnlyIn
 *  net.minecraftforge.client.model.generators.ModelFile
 */
package com.verr1.controlcraft.content.links.ff;

import com.simibubi.create.foundation.gui.ScreenOpener;
import com.tterrag.registrate.providers.DataGenContext;
import com.tterrag.registrate.providers.RegistrateBlockstateProvider;
import com.tterrag.registrate.util.nullness.NonNullBiConsumer;
import com.verr1.controlcraft.content.gui.factory.CimulinkUIFactory;
import com.verr1.controlcraft.content.links.CimulinkBlock;
import com.verr1.controlcraft.content.links.ff.FFBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.game.port.types.FFTypes;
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
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.model.generators.ModelFile;

public class FFBlock
extends CimulinkBlock<FFBlockEntity> {
    public static final String ID = "ff";
    public static final EnumProperty<FFTypes> TYPE = EnumProperty.m_61587_((String)"ff_types", FFTypes.class);

    public FFBlock(BlockBehaviour.Properties p) {
        super(p);
    }

    @Override
    public void m_7926_(StateDefinition.Builder<Block, BlockState> builder2) {
        builder2.m_61104_(new Property[]{TYPE});
        super.m_7926_(builder2);
    }

    @Override
    @OnlyIn(value=Dist.CLIENT)
    public void displayScreen(BlockPos p) {
        ScreenOpener.open((Screen)CimulinkUIFactory.createFFScreen(p));
    }

    public Class<FFBlockEntity> getBlockEntityClass() {
        return FFBlockEntity.class;
    }

    public BlockEntityType<? extends FFBlockEntity> getBlockEntityType() {
        return (BlockEntityType)CimulinkBlockEntities.FF_BLOCKENTITY.get();
    }

    public static class FFDataGenerator {
        public static <T extends DirectionalBlock> NonNullBiConsumer<DataGenContext<Block, T>, RegistrateBlockstateProvider> generate() {
            return (c, p) -> p.directionalBlock((Block)c.get(), FFDataGenerator.modelFunc(c, p));
        }

        private static <T extends DirectionalBlock> Function<BlockState, ModelFile> modelFunc(DataGenContext<Block, T> c, RegistrateBlockstateProvider p) {
            return state -> {
                FFTypes type = (FFTypes)((Object)state.m_61143_(TYPE));
                String name = c.getName();
                String fileName = switch (type) {
                    default -> throw new IncompatibleClassChangeError();
                    case FFTypes.T_FF, FFTypes.ASYNC_T_FF -> "t";
                    case FFTypes.D_FF, FFTypes.ASYNC_D_FF -> "d";
                    case FFTypes.JK_FF, FFTypes.ASYNC_JK_FF -> "jk";
                    case FFTypes.RS_FF, FFTypes.ASYNC_RS_FF -> "rs";
                };
                return p.models().getExistingFile(p.modLoc("block/" + name + "/" + fileName));
            };
        }
    }
}


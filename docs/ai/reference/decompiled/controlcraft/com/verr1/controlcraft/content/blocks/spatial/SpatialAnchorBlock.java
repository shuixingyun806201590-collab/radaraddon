/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.content.equipment.wrench.IWrenchable
 *  com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock
 *  com.simibubi.create.foundation.block.IBE
 *  com.simibubi.create.foundation.data.BlockStateGen
 *  com.simibubi.create.foundation.gui.ScreenOpener
 *  com.tterrag.registrate.providers.DataGenContext
 *  com.tterrag.registrate.providers.RegistrateBlockstateProvider
 *  com.tterrag.registrate.util.nullness.NonNullBiConsumer
 *  net.minecraft.client.gui.screens.Screen
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.world.InteractionHand
 *  net.minecraft.world.InteractionResult
 *  net.minecraft.world.entity.player.Player
 *  net.minecraft.world.item.context.UseOnContext
 *  net.minecraft.world.level.BlockGetter
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.level.LevelReader
 *  net.minecraft.world.level.block.Block
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockBehaviour$Properties
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraft.world.level.block.state.StateDefinition$Builder
 *  net.minecraft.world.level.block.state.properties.BooleanProperty
 *  net.minecraft.world.level.block.state.properties.Property
 *  net.minecraft.world.phys.BlockHitResult
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.api.distmarker.OnlyIn
 *  net.minecraftforge.client.model.generators.ModelFile
 */
package com.verr1.controlcraft.content.blocks.spatial;

import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import com.simibubi.create.foundation.data.BlockStateGen;
import com.simibubi.create.foundation.gui.ScreenOpener;
import com.tterrag.registrate.providers.DataGenContext;
import com.tterrag.registrate.providers.RegistrateBlockstateProvider;
import com.tterrag.registrate.util.nullness.NonNullBiConsumer;
import com.verr1.controlcraft.content.blocks.spatial.SpatialAnchorBlockEntity;
import com.verr1.controlcraft.content.gui.factory.GenericUIFactory;
import com.verr1.controlcraft.foundation.api.common.ISignalAcceptor;
import com.verr1.controlcraft.registry.ControlCraftBlockEntities;
import java.util.function.BiFunction;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.model.generators.ModelFile;

public class SpatialAnchorBlock
extends DirectionalAxisKineticBlock
implements IBE<SpatialAnchorBlockEntity>,
IWrenchable,
ISignalAcceptor {
    public static final String ID = "spatial_anchor";
    public static final BooleanProperty FLIPPED = BooleanProperty.m_61465_((String)"flipped");

    public SpatialAnchorBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    protected void m_7926_(StateDefinition.Builder<Block, BlockState> builder2) {
        super.m_7926_(builder2);
        builder2.m_61104_(new Property[]{FLIPPED});
    }

    @OnlyIn(value=Dist.CLIENT)
    protected void displayScreen(BlockPos pos) {
        ScreenOpener.open((Screen)GenericUIFactory.createSpatialAnchorScreen(pos));
    }

    public void m_6861_(BlockState state, Level worldIn, BlockPos pos, Block blockIn, BlockPos fromPos, boolean isMoving) {
        ISignalAcceptor.super.onNeighborChanged(state, worldIn, pos, blockIn, fromPos, isMoving);
    }

    public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
        return false;
    }

    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        if (context.m_43719_() != state.m_61143_((Property)FACING)) {
            return super.onWrenched(state, context);
        }
        if (((Boolean)state.m_61143_((Property)FLIPPED)).booleanValue()) {
            super.onWrenched(state, context);
        }
        this.withBlockEntityDo((BlockGetter)context.m_43725_(), context.m_8083_(), SpatialAnchorBlockEntity::flip);
        return InteractionResult.PASS;
    }

    public InteractionResult m_6227_(BlockState state, Level worldIn, BlockPos pos, Player player, InteractionHand handIn, BlockHitResult hit) {
        if (worldIn.f_46443_ && handIn == InteractionHand.MAIN_HAND && player.m_21120_(InteractionHand.MAIN_HAND).m_41619_() && !player.m_6144_()) {
            this.displayScreen(pos);
            return InteractionResult.PASS;
        }
        return InteractionResult.PASS;
    }

    public Class<SpatialAnchorBlockEntity> getBlockEntityClass() {
        return SpatialAnchorBlockEntity.class;
    }

    public BlockEntityType<? extends SpatialAnchorBlockEntity> getBlockEntityType() {
        return (BlockEntityType)ControlCraftBlockEntities.SPATIAL_ANCHOR_BLOCKENTITY.get();
    }

    public static class SpatialAnchorDataGenerator {
        public static <T extends DirectionalAxisKineticBlock> NonNullBiConsumer<DataGenContext<Block, T>, RegistrateBlockstateProvider> generate() {
            return (c, p) -> BlockStateGen.directionalAxisBlock((DataGenContext)c, (RegistrateBlockstateProvider)p, SpatialAnchorDataGenerator.modelFunc(c, p));
        }

        private static <T extends DirectionalAxisKineticBlock> BiFunction<BlockState, Boolean, ModelFile> modelFunc(DataGenContext<Block, T> c, RegistrateBlockstateProvider p) {
            return (state, vertical) -> {
                boolean flipped = (Boolean)state.m_61143_((Property)FLIPPED);
                String verticalFix = vertical != false ? "vertical" : "horizontal";
                String flippedFix = flipped ? "_flipped" : "";
                String name = c.getName();
                return p.models().getExistingFile(p.modLoc("block/" + name + "/" + verticalFix + flippedFix));
            };
        }
    }
}


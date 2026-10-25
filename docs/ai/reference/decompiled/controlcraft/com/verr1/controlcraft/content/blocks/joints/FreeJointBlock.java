/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.block.IBE
 *  com.tterrag.registrate.providers.DataGenContext
 *  com.tterrag.registrate.providers.RegistrateBlockstateProvider
 *  com.tterrag.registrate.util.nullness.NonNullBiConsumer
 *  net.minecraft.world.level.block.Block
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockBehaviour$Properties
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraftforge.client.model.generators.ModelFile
 */
package com.verr1.controlcraft.content.blocks.joints;

import com.simibubi.create.foundation.block.IBE;
import com.tterrag.registrate.providers.DataGenContext;
import com.tterrag.registrate.providers.RegistrateBlockstateProvider;
import com.tterrag.registrate.util.nullness.NonNullBiConsumer;
import com.verr1.controlcraft.content.blocks.joints.AbstractJointBlock;
import com.verr1.controlcraft.content.blocks.joints.FreeJointBlockEntity;
import com.verr1.controlcraft.foundation.type.JointLevel;
import com.verr1.controlcraft.registry.ControlCraftBlockEntities;
import java.util.function.Function;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.model.generators.ModelFile;

public class FreeJointBlock
extends AbstractJointBlock
implements IBE<FreeJointBlockEntity> {
    public static final String ID = "sphere_hinge";

    public FreeJointBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    public Class<FreeJointBlockEntity> getBlockEntityClass() {
        return FreeJointBlockEntity.class;
    }

    public BlockEntityType<? extends FreeJointBlockEntity> getBlockEntityType() {
        return (BlockEntityType)ControlCraftBlockEntities.SPHERE_HINGE_BLOCKENTITY.get();
    }

    public static class DirectionalAdjustableHingeDataGenerator {
        public static <T extends Block> NonNullBiConsumer<DataGenContext<Block, T>, RegistrateBlockstateProvider> generate() {
            return (c, p) -> p.directionalBlock((Block)c.get(), DirectionalAdjustableHingeDataGenerator.getModelFunc(c, p));
        }

        public static <T extends Block> Function<BlockState, ModelFile> getModelFunc(DataGenContext<Block, T> context, RegistrateBlockstateProvider prov) {
            return blockState -> {
                String levelName = ((JointLevel)((Object)((Object)blockState.m_61143_(AbstractJointBlock.LEVEL)))).name().toLowerCase();
                String name = context.getName();
                return prov.models().getExistingFile(prov.modLoc("block/" + name + "/" + levelName));
            };
        }
    }
}


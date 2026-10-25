/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock
 *  com.simibubi.create.foundation.block.IBE
 *  com.simibubi.create.foundation.data.BlockStateGen
 *  com.tterrag.registrate.providers.DataGenContext
 *  com.tterrag.registrate.providers.RegistrateBlockstateProvider
 *  com.tterrag.registrate.util.nullness.NonNullBiConsumer
 *  com.tterrag.registrate.util.nullness.NonNullBiFunction
 *  net.minecraft.world.level.block.Block
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockBehaviour$Properties
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraft.world.level.block.state.StateDefinition$Builder
 *  net.minecraft.world.level.block.state.properties.Property
 *  net.minecraftforge.client.model.generators.ModelFile
 */
package com.verr1.controlcraft.content.blocks.joints;

import com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import com.simibubi.create.foundation.data.BlockStateGen;
import com.tterrag.registrate.providers.DataGenContext;
import com.tterrag.registrate.providers.RegistrateBlockstateProvider;
import com.tterrag.registrate.util.nullness.NonNullBiConsumer;
import com.tterrag.registrate.util.nullness.NonNullBiFunction;
import com.verr1.controlcraft.content.blocks.joints.AbstractJointBlock;
import com.verr1.controlcraft.content.blocks.joints.RevoluteJointBlockEntity;
import com.verr1.controlcraft.foundation.type.JointLevel;
import com.verr1.controlcraft.registry.ControlCraftBlockEntities;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraftforge.client.model.generators.ModelFile;

public class RevoluteJointBlock
extends AbstractJointBlock
implements IBE<RevoluteJointBlockEntity> {
    public static final String ID = "revolute_joint";

    public RevoluteJointBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    @Override
    protected void m_7926_(StateDefinition.Builder<Block, BlockState> builder2) {
        super.m_7926_(builder2);
        builder2.m_61104_(new Property[]{FLIPPED});
    }

    public Class<RevoluteJointBlockEntity> getBlockEntityClass() {
        return RevoluteJointBlockEntity.class;
    }

    public BlockEntityType<? extends RevoluteJointBlockEntity> getBlockEntityType() {
        return (BlockEntityType)ControlCraftBlockEntities.REVOLUTE_JOINT_BLOCKENTITY.get();
    }

    public static class RevoluteJointDataGenerator {
        public static <T extends DirectionalAxisKineticBlock> NonNullBiConsumer<DataGenContext<Block, T>, RegistrateBlockstateProvider> generate() {
            return (c, p) -> BlockStateGen.directionalAxisBlock((DataGenContext)c, (RegistrateBlockstateProvider)p, RevoluteJointDataGenerator.getModelFunc(c, p));
        }

        public static <T extends Block> NonNullBiFunction<BlockState, Boolean, ModelFile> getModelFunc(DataGenContext<Block, T> context, RegistrateBlockstateProvider prov) {
            return (blockState, isVertical) -> {
                String levelName = ((JointLevel)((Object)((Object)blockState.m_61143_(AbstractJointBlock.LEVEL)))).name().toLowerCase();
                String vertical = isVertical != false ? "_vertical" : "_horizontal";
                String name = context.getName();
                return prov.models().getExistingFile(prov.modLoc("block/" + name + "/" + levelName + vertical));
            };
        }
    }
}


/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.content.contraptions.ITransformableBlock
 *  com.simibubi.create.content.contraptions.StructureTransform
 *  com.simibubi.create.content.contraptions.bearing.BearingBlock
 *  com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock
 *  com.simibubi.create.content.kinetics.base.IRotate
 *  com.simibubi.create.foundation.block.IBE
 *  com.simibubi.create.foundation.gui.ScreenOpener
 *  com.simibubi.create.foundation.utility.Iterate
 *  com.tterrag.registrate.providers.DataGenContext
 *  com.tterrag.registrate.providers.RegistrateBlockstateProvider
 *  com.tterrag.registrate.util.nullness.NonNullBiConsumer
 *  net.minecraft.client.gui.screens.Screen
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.core.Direction$Axis
 *  net.minecraft.core.Direction$AxisDirection
 *  net.minecraft.world.InteractionHand
 *  net.minecraft.world.InteractionResult
 *  net.minecraft.world.entity.player.Player
 *  net.minecraft.world.item.BlockItem
 *  net.minecraft.world.item.Item
 *  net.minecraft.world.item.ItemStack
 *  net.minecraft.world.item.context.BlockPlaceContext
 *  net.minecraft.world.item.context.UseOnContext
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.level.LevelReader
 *  net.minecraft.world.level.block.Block
 *  net.minecraft.world.level.block.Rotation
 *  net.minecraft.world.level.block.entity.BlockEntity
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockBehaviour$Properties
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraft.world.level.block.state.StateDefinition$Builder
 *  net.minecraft.world.level.block.state.properties.BooleanProperty
 *  net.minecraft.world.level.block.state.properties.IntegerProperty
 *  net.minecraft.world.level.block.state.properties.Property
 *  net.minecraft.world.phys.BlockHitResult
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.api.distmarker.OnlyIn
 *  net.minecraftforge.client.model.generators.ConfiguredModel
 *  net.minecraftforge.client.model.generators.ModelFile
 */
package com.verr1.controlcraft.content.blocks.flap;

import com.simibubi.create.content.contraptions.ITransformableBlock;
import com.simibubi.create.content.contraptions.StructureTransform;
import com.simibubi.create.content.contraptions.bearing.BearingBlock;
import com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock;
import com.simibubi.create.content.kinetics.base.IRotate;
import com.simibubi.create.foundation.block.IBE;
import com.simibubi.create.foundation.gui.ScreenOpener;
import com.simibubi.create.foundation.utility.Iterate;
import com.tterrag.registrate.providers.DataGenContext;
import com.tterrag.registrate.providers.RegistrateBlockstateProvider;
import com.tterrag.registrate.util.nullness.NonNullBiConsumer;
import com.verr1.controlcraft.content.blocks.flap.CompactFlapBlockEntity;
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
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.model.generators.ConfiguredModel;
import net.minecraftforge.client.model.generators.ModelFile;

public class CompactFlapBlock
extends BearingBlock
implements ISignalAcceptor,
IBE<CompactFlapBlockEntity>,
ITransformableBlock {
    public static final String ID = "compact_flap";
    public static final IntegerProperty OFFSET = IntegerProperty.m_61631_((String)"offset_mode", (int)0, (int)2);
    public static final BooleanProperty INVISIBLE = BooleanProperty.m_61465_((String)"invisible");

    public CompactFlapBlock(BlockBehaviour.Properties p_52591_) {
        super(p_52591_);
        this.m_49959_((BlockState)((BlockState)this.m_49966_().m_61124_((Property)INVISIBLE, (Comparable)Boolean.valueOf(false))).m_61124_((Property)OFFSET, (Comparable)Integer.valueOf(0)));
    }

    protected Direction getFacingForPlacement(BlockPlaceContext context) {
        Direction facing = context.m_7820_().m_122424_();
        if (context.m_43723_() != null && context.m_43723_().m_6144_()) {
            facing = facing.m_122424_();
        }
        return facing;
    }

    protected boolean getAxisAlignmentForPlacement(BlockPlaceContext context) {
        return context.m_8125_().m_122434_() == Direction.Axis.X;
    }

    public InteractionResult onSneakWrenched(BlockState state, UseOnContext context) {
        Level world = context.m_43725_();
        BlockPos pos = context.m_8083_();
        world.m_7731_(pos, (BlockState)state.m_61122_((Property)INVISIBLE), 3);
        return InteractionResult.SUCCESS;
    }

    public BlockState m_5573_(BlockPlaceContext context) {
        Direction facing = this.getFacingForPlacement(context);
        BlockPos pos = context.m_8083_();
        Level world = context.m_43725_();
        boolean alongFirst = false;
        Direction.Axis faceAxis = facing.m_122434_();
        if (faceAxis.m_122479_()) {
            alongFirst = faceAxis == Direction.Axis.Z;
            Direction positivePerpendicular = faceAxis == Direction.Axis.X ? Direction.SOUTH : Direction.EAST;
            boolean shaftAbove = this.prefersConnectionTo((LevelReader)world, pos, Direction.UP, true);
            boolean shaftBelow = this.prefersConnectionTo((LevelReader)world, pos, Direction.DOWN, true);
            boolean preferLeft = this.prefersConnectionTo((LevelReader)world, pos, positivePerpendicular, false);
            boolean preferRight = this.prefersConnectionTo((LevelReader)world, pos, positivePerpendicular.m_122424_(), false);
            if (shaftAbove || shaftBelow || preferLeft || preferRight) {
                boolean bl = alongFirst = faceAxis == Direction.Axis.X;
            }
        }
        if (faceAxis.m_122478_()) {
            alongFirst = this.getAxisAlignmentForPlacement(context);
            Direction prefferedSide = null;
            for (Direction side : Iterate.horizontalDirections) {
                if (!this.prefersConnectionTo((LevelReader)world, pos, side, true) && !this.prefersConnectionTo((LevelReader)world, pos, side.m_122427_(), false)) continue;
                if (prefferedSide != null && prefferedSide.m_122434_() != side.m_122434_()) {
                    prefferedSide = null;
                    break;
                }
                prefferedSide = side;
            }
            if (prefferedSide != null) {
                alongFirst = prefferedSide.m_122434_() == Direction.Axis.X;
            }
        }
        return (BlockState)((BlockState)this.m_49966_().m_61124_((Property)FACING, (Comparable)facing)).m_61124_((Property)DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE, (Comparable)Boolean.valueOf(alongFirst));
    }

    protected boolean prefersConnectionTo(LevelReader reader, BlockPos pos, Direction facing, boolean shaftAxis) {
        if (!shaftAxis) {
            return false;
        }
        BlockPos neighbourPos = pos.m_121945_(facing);
        BlockState blockState = reader.m_8055_(neighbourPos);
        Block block = blockState.m_60734_();
        return block instanceof IRotate && ((IRotate)block).hasShaftTowards(reader, neighbourPos, blockState, facing.m_122424_());
    }

    public Direction.Axis getRotationAxis(BlockState state) {
        Direction.Axis pistonAxis = ((Direction)state.m_61143_((Property)FACING)).m_122434_();
        boolean alongFirst = (Boolean)state.m_61143_((Property)DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE);
        if (pistonAxis == Direction.Axis.X) {
            return alongFirst ? Direction.Axis.Y : Direction.Axis.Z;
        }
        if (pistonAxis == Direction.Axis.Y) {
            return alongFirst ? Direction.Axis.X : Direction.Axis.Z;
        }
        if (pistonAxis == Direction.Axis.Z) {
            return alongFirst ? Direction.Axis.X : Direction.Axis.Y;
        }
        throw new IllegalStateException("Unknown axis??");
    }

    public BlockState m_6843_(BlockState state, Rotation rot) {
        if (rot.ordinal() % 2 == 1) {
            state = (BlockState)state.m_61122_((Property)DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE);
        }
        return super.m_6843_(state, rot);
    }

    public BlockState transform(BlockState state, StructureTransform transform) {
        if (transform.mirror != null) {
            state = this.m_6943_(state, transform.mirror);
        }
        if (transform.rotationAxis == Direction.Axis.Y) {
            return this.m_6843_(state, transform.rotation);
        }
        Direction newFacing = transform.rotateFacing((Direction)state.m_61143_((Property)FACING));
        if (transform.rotationAxis == newFacing.m_122434_() && transform.rotation.ordinal() % 2 == 1) {
            state = (BlockState)state.m_61122_((Property)DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE);
        }
        return (BlockState)state.m_61124_((Property)FACING, (Comparable)newFacing);
    }

    protected void m_7926_(StateDefinition.Builder<Block, BlockState> builder2) {
        builder2.m_61104_(new Property[]{OFFSET, DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE, INVISIBLE});
        super.m_7926_(builder2);
    }

    @OnlyIn(value=Dist.CLIENT)
    public void displayScreen(BlockPos p) {
        ScreenOpener.open((Screen)GenericUIFactory.createCompactFlapScreen(p));
    }

    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        if (context.m_43719_().m_122434_().equals((Object)((Direction)state.m_61143_((Property)FACING)).m_122434_())) {
            return super.onWrenched(state, context);
        }
        if (context.m_43725_().f_46443_) {
            return InteractionResult.SUCCESS;
        }
        context.m_43725_().m_7731_(context.m_8083_(), (BlockState)state.m_61122_((Property)OFFSET), 3);
        return InteractionResult.SUCCESS;
    }

    public void m_6861_(BlockState state, Level worldIn, BlockPos pos, Block blockIn, BlockPos fromPos, boolean isMoving) {
        ISignalAcceptor.super.onNeighborChanged(state, worldIn, pos, blockIn, fromPos, isMoving);
    }

    public static Direction getVerticalAxis(BlockState state) {
        Direction facing = (Direction)state.m_61143_((Property)FACING);
        boolean axis = (Boolean)state.m_61143_((Property)DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE);
        if (!facing.m_122434_().equals((Object)Direction.Axis.Y)) {
            boolean vertical = axis && facing.m_122434_() == Direction.Axis.X || !axis && facing.m_122434_() == Direction.Axis.Z;
            Direction left = facing.m_175362_(Direction.Axis.Y);
            return vertical ? left : Direction.UP;
        }
        Direction dir0 = axis ? Direction.NORTH : Direction.EAST;
        return facing.m_122421_() == Direction.AxisDirection.POSITIVE ? dir0 : dir0.m_122424_();
    }

    public static double getVerticalOffset(BlockState state) {
        int off = (Integer)state.m_61143_((Property)OFFSET);
        return off == 0 ? 0.0 : (off == 2 ? 0.5 : -0.5);
    }

    public InteractionResult m_6227_(BlockState state, Level worldIn, BlockPos pos, Player player, InteractionHand handIn, BlockHitResult hit) {
        Item item;
        ItemStack heldItem = player.m_21120_(handIn);
        if (!heldItem.m_41619_() && (item = heldItem.m_41720_()) instanceof BlockItem) {
            BlockItem blockItem = (BlockItem)item;
            BlockEntity blockEntity = worldIn.m_7702_(pos);
            if (!(blockEntity instanceof CompactFlapBlockEntity)) {
                return InteractionResult.PASS;
            }
            CompactFlapBlockEntity be = (CompactFlapBlockEntity)blockEntity;
            if (worldIn.f_46443_) {
                return InteractionResult.SUCCESS;
            }
            be.setRenderMaterial(blockItem.m_40614_().m_49966_());
            return InteractionResult.SUCCESS;
        }
        if (worldIn.f_46443_ && handIn == InteractionHand.MAIN_HAND && heldItem.m_41619_() && !player.m_6144_()) {
            this.displayScreen(pos);
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }

    public Class<CompactFlapBlockEntity> getBlockEntityClass() {
        return CompactFlapBlockEntity.class;
    }

    public BlockEntityType<? extends CompactFlapBlockEntity> getBlockEntityType() {
        return (BlockEntityType)ControlCraftBlockEntities.COMPACT_FLAP_BLOCKENTITY.get();
    }

    public static class CompactFlapDataGenerator {
        public static NonNullBiConsumer<DataGenContext<Block, CompactFlapBlock>, RegistrateBlockstateProvider> generate() {
            return (c, p) -> CompactFlapDataGenerator.directionalAxisBlock((DataGenContext<Block, CompactFlapBlock>)c, p, CompactFlapDataGenerator.modelFunc(c, p));
        }

        private static <T extends CompactFlapBlock> BiFunction<BlockState, Boolean, ModelFile> modelFunc(DataGenContext<Block, T> c, RegistrateBlockstateProvider p) {
            return (state, vertical) -> {
                String verticalFix;
                String name = c.getName();
                int off = (Integer)state.m_61143_((Property)OFFSET);
                boolean invisible = (Boolean)state.m_61143_((Property)INVISIBLE);
                if (invisible) {
                    return p.models().getExistingFile(p.modLoc("block/" + name + "/block_invisible"));
                }
                String string = verticalFix = vertical != false ? "_n" : "_p";
                String flippedFix = off == 0 ? "_m" : (off == 1 ? "_u" : "_d");
                return p.models().getExistingFile(p.modLoc("block/" + name + "/block" + verticalFix + flippedFix));
            };
        }

        public static void directionalAxisBlock(DataGenContext<Block, CompactFlapBlock> ctx, RegistrateBlockstateProvider prov, BiFunction<BlockState, Boolean, ModelFile> modelFunc) {
            prov.getVariantBuilder((Block)ctx.getEntry()).forAllStates(state -> {
                int xRot;
                boolean vertical;
                boolean alongFirst = (Boolean)state.m_61143_((Property)DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE);
                Direction direction = (Direction)state.m_61143_((Property)DirectionalAxisKineticBlock.FACING);
                boolean bl = direction.m_122434_().m_122479_() && direction.m_122434_() == Direction.Axis.X == alongFirst ? true : (vertical = false);
                int n = direction == Direction.DOWN ? 270 : (xRot = direction == Direction.UP ? 90 : 0);
                int yRot = direction.m_122434_().m_122478_() ? (alongFirst ? 0 : 90) : (int)direction.m_122435_();
                return ConfiguredModel.builder().modelFile((ModelFile)modelFunc.apply((BlockState)state, vertical)).rotationX(xRot).rotationY(yRot).build();
            });
        }
    }
}


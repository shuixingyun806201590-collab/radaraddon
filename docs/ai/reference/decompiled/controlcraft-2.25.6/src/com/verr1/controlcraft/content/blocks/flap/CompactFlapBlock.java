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
import com.verr1.controlcraft.content.gui.factory.GenericUIFactory;
import com.verr1.controlcraft.foundation.api.common.ISignalAcceptor;
import com.verr1.controlcraft.registry.ControlCraftBlockEntities;
import java.util.function.BiFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.Direction.AxisDirection;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.model.generators.ConfiguredModel;
import net.minecraftforge.client.model.generators.ModelFile;

public class CompactFlapBlock extends BearingBlock implements ISignalAcceptor, IBE<CompactFlapBlockEntity>, ITransformableBlock {
   public static final String ID = "compact_flap";
   public static final IntegerProperty OFFSET = IntegerProperty.m_61631_("offset_mode", 0, 2);
   public static final BooleanProperty INVISIBLE = BooleanProperty.m_61465_("invisible");

   public CompactFlapBlock(Properties p_52591_) {
      super(p_52591_);
      this.m_49959_((BlockState)((BlockState)this.m_49966_().m_61124_(INVISIBLE, false)).m_61124_(OFFSET, 0));
   }

   protected Direction getFacingForPlacement(BlockPlaceContext context) {
      Direction facing = context.m_7820_().m_122424_();
      if (context.m_43723_() != null && context.m_43723_().m_6144_()) {
         facing = facing.m_122424_();
      }

      return facing;
   }

   protected boolean getAxisAlignmentForPlacement(BlockPlaceContext context) {
      return context.m_8125_().m_122434_() == Axis.X;
   }

   public InteractionResult onSneakWrenched(BlockState state, UseOnContext context) {
      Level world = context.m_43725_();
      BlockPos pos = context.m_8083_();
      world.m_7731_(pos, (BlockState)state.m_61122_(INVISIBLE), 3);
      return InteractionResult.SUCCESS;
   }

   public BlockState m_5573_(BlockPlaceContext context) {
      Direction facing = this.getFacingForPlacement(context);
      BlockPos pos = context.m_8083_();
      Level world = context.m_43725_();
      boolean alongFirst = false;
      Axis faceAxis = facing.m_122434_();
      if (faceAxis.m_122479_()) {
         alongFirst = faceAxis == Axis.Z;
         Direction positivePerpendicular = faceAxis == Axis.X ? Direction.SOUTH : Direction.EAST;
         boolean shaftAbove = this.prefersConnectionTo(world, pos, Direction.UP, true);
         boolean shaftBelow = this.prefersConnectionTo(world, pos, Direction.DOWN, true);
         boolean preferLeft = this.prefersConnectionTo(world, pos, positivePerpendicular, false);
         boolean preferRight = this.prefersConnectionTo(world, pos, positivePerpendicular.m_122424_(), false);
         if (shaftAbove || shaftBelow || preferLeft || preferRight) {
            alongFirst = faceAxis == Axis.X;
         }
      }

      if (faceAxis.m_122478_()) {
         alongFirst = this.getAxisAlignmentForPlacement(context);
         Direction prefferedSide = null;

         for (Direction side : Iterate.horizontalDirections) {
            if (this.prefersConnectionTo(world, pos, side, true) || this.prefersConnectionTo(world, pos, side.m_122427_(), false)) {
               if (prefferedSide != null && prefferedSide.m_122434_() != side.m_122434_()) {
                  prefferedSide = null;
                  break;
               }

               prefferedSide = side;
            }
         }

         if (prefferedSide != null) {
            alongFirst = prefferedSide.m_122434_() == Axis.X;
         }
      }

      return (BlockState)((BlockState)this.m_49966_().m_61124_(FACING, facing)).m_61124_(DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE, alongFirst);
   }

   protected boolean prefersConnectionTo(LevelReader reader, BlockPos pos, Direction facing, boolean shaftAxis) {
      if (!shaftAxis) {
         return false;
      } else {
         BlockPos neighbourPos = pos.m_121945_(facing);
         BlockState blockState = reader.m_8055_(neighbourPos);
         Block block = blockState.m_60734_();
         return block instanceof IRotate && ((IRotate)block).hasShaftTowards(reader, neighbourPos, blockState, facing.m_122424_());
      }
   }

   public Axis getRotationAxis(BlockState state) {
      Axis pistonAxis = ((Direction)state.m_61143_(FACING)).m_122434_();
      boolean alongFirst = (Boolean)state.m_61143_(DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE);
      if (pistonAxis == Axis.X) {
         return alongFirst ? Axis.Y : Axis.Z;
      } else if (pistonAxis == Axis.Y) {
         return alongFirst ? Axis.X : Axis.Z;
      } else if (pistonAxis == Axis.Z) {
         return alongFirst ? Axis.X : Axis.Y;
      } else {
         throw new IllegalStateException("Unknown axis??");
      }
   }

   public BlockState m_6843_(BlockState state, Rotation rot) {
      if (rot.ordinal() % 2 == 1) {
         state = (BlockState)state.m_61122_(DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE);
      }

      return super.m_6843_(state, rot);
   }

   public BlockState transform(BlockState state, StructureTransform transform) {
      if (transform.mirror != null) {
         state = this.m_6943_(state, transform.mirror);
      }

      if (transform.rotationAxis == Axis.Y) {
         return this.m_6843_(state, transform.rotation);
      } else {
         Direction newFacing = transform.rotateFacing((Direction)state.m_61143_(FACING));
         if (transform.rotationAxis == newFacing.m_122434_() && transform.rotation.ordinal() % 2 == 1) {
            state = (BlockState)state.m_61122_(DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE);
         }

         return (BlockState)state.m_61124_(FACING, newFacing);
      }
   }

   protected void m_7926_(Builder<Block, BlockState> builder) {
      builder.m_61104_(new Property[]{OFFSET, DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE, INVISIBLE});
      super.m_7926_(builder);
   }

   @OnlyIn(Dist.CLIENT)
   public void displayScreen(BlockPos p) {
      ScreenOpener.open(GenericUIFactory.createCompactFlapScreen(p));
   }

   public InteractionResult onWrenched(BlockState state, UseOnContext context) {
      if (context.m_43719_().m_122434_().equals(((Direction)state.m_61143_(FACING)).m_122434_())) {
         return super.onWrenched(state, context);
      } else if (context.m_43725_().f_46443_) {
         return InteractionResult.SUCCESS;
      } else {
         context.m_43725_().m_7731_(context.m_8083_(), (BlockState)state.m_61122_(OFFSET), 3);
         return InteractionResult.SUCCESS;
      }
   }

   public void m_6861_(BlockState state, Level worldIn, BlockPos pos, Block blockIn, BlockPos fromPos, boolean isMoving) {
      ISignalAcceptor.super.onNeighborChanged(state, worldIn, pos, blockIn, fromPos, isMoving);
   }

   public static Direction getVerticalAxis(BlockState state) {
      Direction facing = (Direction)state.m_61143_(FACING);
      boolean axis = (Boolean)state.m_61143_(DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE);
      if (facing.m_122434_().equals(Axis.Y)) {
         Direction dir0 = axis ? Direction.NORTH : Direction.EAST;
         return facing.m_122421_() == AxisDirection.POSITIVE ? dir0 : dir0.m_122424_();
      } else {
         boolean vertical = axis && facing.m_122434_() == Axis.X || !axis && facing.m_122434_() == Axis.Z;
         Direction left = facing.m_175362_(Axis.Y);
         return vertical ? left : Direction.UP;
      }
   }

   public static double getVerticalOffset(BlockState state) {
      int off = (Integer)state.m_61143_(OFFSET);
      return off == 0 ? 0.0 : (off == 2 ? 0.5 : -0.5);
   }

   public InteractionResult m_6227_(BlockState state, Level worldIn, BlockPos pos, Player player, InteractionHand handIn, BlockHitResult hit) {
      ItemStack heldItem = player.m_21120_(handIn);
      if (!heldItem.m_41619_() && heldItem.m_41720_() instanceof BlockItem blockItem) {
         if (!(worldIn.m_7702_(pos) instanceof CompactFlapBlockEntity be)) {
            return InteractionResult.PASS;
         }

         if (worldIn.f_46443_) {
            return InteractionResult.SUCCESS;
         } else {
            be.setRenderMaterial(blockItem.m_40614_().m_49966_());
            return InteractionResult.SUCCESS;
         }
      } else if (worldIn.f_46443_ && handIn == InteractionHand.MAIN_HAND && heldItem.m_41619_() && !player.m_6144_()) {
         this.displayScreen(pos);
         return InteractionResult.SUCCESS;
      } else {
         return InteractionResult.PASS;
      }
   }

   public Class<CompactFlapBlockEntity> getBlockEntityClass() {
      return CompactFlapBlockEntity.class;
   }

   public BlockEntityType<? extends CompactFlapBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends CompactFlapBlockEntity>)ControlCraftBlockEntities.COMPACT_FLAP_BLOCKENTITY.get();
   }

   public static class CompactFlapDataGenerator {
      public static NonNullBiConsumer<DataGenContext<Block, CompactFlapBlock>, RegistrateBlockstateProvider> generate() {
         return (c, p) -> directionalAxisBlock(c, p, modelFunc(c, p));
      }

      private static <T extends CompactFlapBlock> BiFunction<BlockState, Boolean, ModelFile> modelFunc(
         DataGenContext<Block, T> c, RegistrateBlockstateProvider p
      ) {
         return (state, vertical) -> {
            String name = c.getName();
            int off = (Integer)state.m_61143_(CompactFlapBlock.OFFSET);
            boolean invisible = (Boolean)state.m_61143_(CompactFlapBlock.INVISIBLE);
            if (invisible) {
               return p.models().getExistingFile(p.modLoc("block/" + name + "/block_invisible"));
            } else {
               String verticalFix = vertical ? "_n" : "_p";
               String flippedFix = off == 0 ? "_m" : (off == 1 ? "_u" : "_d");
               return p.models().getExistingFile(p.modLoc("block/" + name + "/block" + verticalFix + flippedFix));
            }
         };
      }

      public static void directionalAxisBlock(
         DataGenContext<Block, CompactFlapBlock> ctx, RegistrateBlockstateProvider prov, BiFunction<BlockState, Boolean, ModelFile> modelFunc
      ) {
         prov.getVariantBuilder((Block)ctx.getEntry()).forAllStates(state -> {
            boolean alongFirst = (Boolean)state.m_61143_(DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE);
            Direction direction = (Direction)state.m_61143_(DirectionalAxisKineticBlock.FACING);
            boolean vertical = direction.m_122434_().m_122479_() && direction.m_122434_() == Axis.X == alongFirst;
            int xRot = direction == Direction.DOWN ? 270 : (direction == Direction.UP ? 90 : 0);
            int yRot = direction.m_122434_().m_122478_() ? (alongFirst ? 0 : 90) : (int)direction.m_122435_();
            return ConfiguredModel.builder().modelFile(modelFunc.apply(state, vertical)).rotationX(xRot).rotationY(yRot).build();
         });
      }
   }
}

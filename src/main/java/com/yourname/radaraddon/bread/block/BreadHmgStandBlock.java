package com.yourname.radaraddon.bread.block;

import com.yourname.radaraddon.bread.block.entity.HeavymachinegunBlockEntity;
import com.yourname.radaraddon.bread.init.BreadStaticBlocks;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Keeps old decoration cells visible until their first interaction creates the gun BE. */
public final class BreadHmgStandBlock extends BreadHmgBlock {
    public static final BooleanProperty ANIMATED = BooleanProperty.create("animated");
    private final BreadStaticSpec shape;

    public BreadHmgStandBlock(BreadStaticSpec shape) {
        this.shape=shape;
        registerDefaultState(defaultBlockState().setValue(ANIMATED,false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) {
        super.createBlockStateDefinition(b);b.add(ANIMATED);
    }
    @Override public RenderShape getRenderShape(BlockState s) {return s.getValue(ANIMATED)?RenderShape.INVISIBLE:RenderShape.MODEL;}
    @Override protected VoxelShape outline(BlockState s) {return shape.shapes().get(s.getValue(FACING).getName());}
    @Override public BlockEntity newBlockEntity(BlockPos p,BlockState s) {return new HeavymachinegunBlockEntity(p,s);}

    private BlockState activate(Level level,BlockPos pos,BlockState state) {
        if(!level.isClientSide&&!state.getValue(ANIMATED)) {
            // Updating the state creates a missing BE for an old decoration without scanning the chunk.
            state=state.setValue(ANIMATED,true);level.setBlock(pos,state,3);
        }
        return state;
    }
    @Override public InteractionResult use(BlockState s,Level l,BlockPos p,Player player,InteractionHand hand,BlockHitResult hit) {
        if(!com.yourname.radaraddon.vs2.VsPhysics.isLiveLevel(l))return InteractionResult.PASS;
        s=activate(l,p,s);l.scheduleTick(p,this,3);return super.use(s,l,p,player,hand,hit);
    }
    @Override public void tick(BlockState s,ServerLevel l,BlockPos p,net.minecraft.util.RandomSource random) {
        if(!com.yourname.radaraddon.vs2.VsPhysics.isLiveLevel(l))return;
        super.tick(activate(l,p,s),l,p,random);
    }
    @Override public void neighborChanged(BlockState s,Level l,BlockPos p,Block neighbor,BlockPos from,boolean moving) {
        if(!l.isClientSide&&com.yourname.radaraddon.vs2.VsPhysics.isLiveLevel(l)&&l.hasNeighborSignal(p)){activate(l,p,s);l.scheduleTick(p,this,3);}
    }
    /** Existing BE id; append all six old decoration block ids to its valid set. */
    public static Block[] validBlocks() {
        return java.util.stream.Stream.concat(java.util.stream.Stream.of(MianbaosModernwarfareModBlocks.HEAVYMACHINEGUN.get()),
                BreadStaticBlocks.BLOCKS.stream().map(net.minecraftforge.registries.RegistryObject::get).filter(b->b instanceof BreadHmgStandBlock))
                .toArray(Block[]::new);
    }
}

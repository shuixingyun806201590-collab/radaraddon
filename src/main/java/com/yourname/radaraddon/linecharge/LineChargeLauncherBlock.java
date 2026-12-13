package com.yourname.radaraddon.linecharge;

import com.yourname.radaraddon.contraption.weapon.ContraptionWeapons;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * UR-77 single-shot line charge bay, 2 long x 1 wide x 1 high, firing forward (FACING) 200 m. Fired by a redstone
 * rising edge on either cell or from the fire-control weapon lists (LaserPodRackScan.fire); reloaded with one
 * ur77_line_charge. LOADED is block state so fire-control scans read it without the block entity.
 */
public class LineChargeLauncherBlock extends HorizontalDirectionalBlock implements EntityBlock {
    public static final EnumProperty<LineChargePart> PART=EnumProperty.create("part",LineChargePart.class);
    public static final BooleanProperty LOADED=BooleanProperty.create("loaded");
    private static final VoxelShape SHAPE=Block.box(0,0,0,16,14,16);

    public LineChargeLauncherBlock(){
        super(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GREEN).strength(3.5f,6f).sound(SoundType.METAL).noOcclusion());
        registerDefaultState(stateDefinition.any().setValue(FACING,Direction.NORTH).setValue(PART,LineChargePart.BACK).setValue(LOADED,false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){b.add(FACING,PART,LOADED);}
    @Override public VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return SHAPE;}
    @Override public RenderShape getRenderShape(BlockState s){return RenderShape.ENTITYBLOCK_ANIMATED;}
    @Override public BlockState rotate(BlockState s,Rotation r){return s.setValue(FACING,r.rotate(s.getValue(FACING)));}
    @Override public BlockState mirror(BlockState s,Mirror m){return s.rotate(m.getRotation(s.getValue(FACING)));}
    @Nullable @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state){
        return state.getValue(PART)==LineChargePart.BACK?new LineChargeLauncherBlockEntity(pos,state):null;
    }

    static Direction toPartner(BlockState s){return s.getValue(PART)==LineChargePart.BACK?s.getValue(FACING):s.getValue(FACING).getOpposite();}
    public static BlockPos backOf(BlockState s,BlockPos pos){return s.getValue(PART)==LineChargePart.BACK?pos:pos.relative(s.getValue(FACING).getOpposite());}

    @Nullable @Override public BlockState getStateForPlacement(BlockPlaceContext ctx){
        Direction f=ctx.getHorizontalDirection();
        BlockPos front=ctx.getClickedPos().relative(f);
        Level level=ctx.getLevel();
        if(!level.getWorldBorder().isWithinBounds(front)||!level.getBlockState(front).canBeReplaced(ctx))return null;
        return defaultBlockState().setValue(FACING,f);
    }
    @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,@Nullable LivingEntity placer,ItemStack stack){
        super.setPlacedBy(level,pos,state,placer,stack);
        if(!level.isClientSide)level.setBlock(pos.relative(state.getValue(FACING)),state.setValue(PART,LineChargePart.FRONT),3);
    }
    @Override public BlockState updateShape(BlockState s,Direction dir,BlockState n,LevelAccessor level,BlockPos pos,BlockPos np){
        if(dir==toPartner(s)){
            boolean partner=n.is(this)&&n.getValue(PART)!=s.getValue(PART)&&n.getValue(FACING)==s.getValue(FACING);
            if(!partner)return Blocks.AIR.defaultBlockState();
            if(n.getValue(LOADED)!=s.getValue(LOADED))return s.setValue(LOADED,n.getValue(LOADED));
        }
        return super.updateShape(s,dir,n,level,pos,np);
    }
    /** The root cell going away (mined, blown up, replaced) takes its rope with it: disarmed, or fading out (UR77-2). */
    @Override public void onRemove(BlockState s,Level level,BlockPos pos,BlockState next,boolean moving){
        if(!moving&&!s.is(next.getBlock())&&level instanceof ServerLevel sl&&s.getValue(PART)==LineChargePart.BACK)LineChargeServer.launcherRemoved(sl,pos);
        super.onRemove(s,level,pos,next,moving);
    }
    /** Breaking the front cell breaks the root too, so the root's loot (launcher, charge if loaded) drops once. */
    @Override public void playerWillDestroy(Level level,BlockPos pos,BlockState s,Player player){
        if(!level.isClientSide&&s.getValue(PART)==LineChargePart.FRONT){
            BlockPos back=backOf(s,pos);
            if(level.getBlockState(back).is(this))level.destroyBlock(back,!player.isCreative(),player);
        }
        super.playerWillDestroy(level,pos,s,player);
    }

    @Override public InteractionResult use(BlockState s,Level level,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit){
        if(!com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(level))return InteractionResult.PASS;
        ItemStack stack=player.getItemInHand(hand);
        BlockPos back=backOf(s,pos);
        BlockState root=ContraptionWeapons.state(level,back);
        if(!root.is(this))return InteractionResult.PASS;
        if(!stack.is(LineChargeRegistry.CHARGE.get())){
            if(!stack.isEmpty())return InteractionResult.PASS;
            if(!level.isClientSide)player.displayClientMessage(Component.translatable(root.getValue(LOADED)?"block.radaraddon.ur77_launcher.loaded":"block.radaraddon.ur77_launcher.empty"),true);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if(root.getValue(LOADED)){
            if(!level.isClientSide)player.displayClientMessage(Component.translatable("block.radaraddon.ur77_launcher.loaded"),true);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if(!(ContraptionWeapons.blockEntity(level,back) instanceof LineChargeLauncherBlockEntity be))return InteractionResult.PASS;
        if(!be.mayReload(level.getGameTime()))return InteractionResult.CONSUME;
        if(!level.isClientSide){
            if(!(level instanceof ServerLevel sl)||!reload(sl,back))return InteractionResult.CONSUME;
            if(!player.getAbilities().instabuild)stack.shrink(1);
            sound(level,back,SoundEvents.IRON_DOOR_CLOSE,.8f,.8f);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
    static void setLoaded(Level level,BlockPos back,BlockState root,boolean loaded){
        ContraptionWeapons.setState(level,back,root.setValue(LOADED,loaded),3);
        BlockPos front=back.relative(root.getValue(FACING));
        BlockState f=ContraptionWeapons.state(level,front);
        if(partner(root,f))ContraptionWeapons.setState(level,front,f.setValue(LOADED,loaded),3);
    }

    private static boolean partner(BlockState back,BlockState front){
        return front.is(back.getBlock())&&front.getValue(PART)==LineChargePart.FRONT&&front.getValue(FACING)==back.getValue(FACING);
    }

    /** Native single-charge admission shared by a real player's item and the authorized AI cooldown supply. */
    public static boolean reload(ServerLevel level,BlockPos rackPos){
        if(!com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(level))return false;
        BlockState s=ContraptionWeapons.state(level,rackPos);
        if(!(s.getBlock() instanceof LineChargeLauncherBlock))return false;
        BlockPos back=backOf(s,rackPos);BlockState root=ContraptionWeapons.state(level,back);
        if(!(root.getBlock() instanceof LineChargeLauncherBlock)||root.getValue(PART)!=LineChargePart.BACK||root.getValue(LOADED)
                ||!partner(root,ContraptionWeapons.state(level,back.relative(root.getValue(FACING)))))return false;
        if(!(ContraptionWeapons.blockEntity(level,back) instanceof LineChargeLauncherBlockEntity be)||!be.mayReload(level.getGameTime()))return false;
        setLoaded(level,back,root,true);be.reloaded();return true;
    }

    private static void sound(Level level,BlockPos back,net.minecraft.sounds.SoundEvent event,float volume,float pitch){
        var mount=ContraptionWeapons.current(level);
        if(mount==null)level.playSound(null,back,event,SoundSource.BLOCKS,volume,pitch);
        else {var at=mount.point(net.minecraft.world.phys.Vec3.atCenterOf(back));level.playSound(null,at.x,at.y,at.z,event,SoundSource.BLOCKS,volume,pitch);}
    }

    @Override public void neighborChanged(BlockState s,Level level,BlockPos pos,Block block,BlockPos from,boolean moving){
        super.neighborChanged(s,level,pos,block,from,moving);
        if(!(level instanceof ServerLevel sl))return;
        BlockPos back=backOf(s,pos);
        BlockState root=level.getBlockState(back);
        if(!root.is(this)||!(level.getBlockEntity(back) instanceof LineChargeLauncherBlockEntity be))return;
        boolean on=level.hasNeighborSignal(back)||level.hasNeighborSignal(back.relative(root.getValue(FACING)));
        boolean rising=on&&!be.powered();
        be.powered(on);
        if(rising)fire(sl,back,null);
    }

    /** Fire-control / redstone entry. rackPos may be either cell. False (nothing consumed) when it cannot fire. */
    public static boolean fire(ServerLevel level,BlockPos rackPos,@Nullable java.util.UUID owner){
        if(!com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(level))return false;
        BlockState s=ContraptionWeapons.state(level,rackPos);
        if(!(s.getBlock() instanceof LineChargeLauncherBlock))return false;
        BlockPos back=backOf(s,rackPos);
        if(com.yourname.radaraddon.bread.cannon.RackNativeFire.blocked(level,back))return false;
        BlockState root=ContraptionWeapons.state(level,back);
        if(!(root.getBlock() instanceof LineChargeLauncherBlock)||!root.getValue(LOADED))return false;
        if(root.getValue(PART)!=LineChargePart.BACK||!partner(root,ContraptionWeapons.state(level,back.relative(root.getValue(FACING)))))return false;
        if(!(ContraptionWeapons.blockEntity(level,back) instanceof LineChargeLauncherBlockEntity be))return false;
        var crew=com.yourname.radaraddon.bread.cannon.RackNativeFire.operator(level,back);
        if(!LineChargeServer.fire(level,back,root.getValue(FACING),crew!=null?crew.getUUID():owner))return false;
        // The SavedData task already exists. Commit the single charge before optional feedback;
        // an effect failure must never leave a loaded bay that can launch that charge again.
        setLoaded(level,back,root,false);
        be.fired(level.getGameTime());
        RuntimeException feedbackFailure=null;
        try { com.yourname.radaraddon.bread.cannon.RackNativeFire.effect(level,back); }
        catch(RuntimeException failure) { feedbackFailure=failure; }
        try { sound(level,back,SoundEvents.PISTON_EXTEND,1f,.6f); }
        catch(RuntimeException failure) {
            if(feedbackFailure==null)feedbackFailure=failure;
            else if(feedbackFailure!=failure)feedbackFailure.addSuppressed(failure);
        }
        if(feedbackFailure!=null)be.feedbackFailed(level,back,feedbackFailure);
        return true;
    }
}

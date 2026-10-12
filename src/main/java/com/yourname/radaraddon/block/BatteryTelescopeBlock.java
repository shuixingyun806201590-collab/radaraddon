package com.yourname.radaraddon.block;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.BatteryTelescopeBlockEntity;
import com.yourname.radaraddon.cannon.BatteryTelescopeBridge;
import com.yourname.radaraddon.network.EnterBatteryTelescopePacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * 炮队镜：独立三脚架光学，自由环视引导视线火控整链齐转。
 */
public class BatteryTelescopeBlock extends BaseEntityBlock {

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape SHAPE = Block.box(2, 0, 2, 14, 16, 14);

    public BatteryTelescopeBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BatteryTelescopeBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide) return null;
        return createTickerHelper(type, RadarAddonMod.BATTERY_TELESCOPE_ENTITY.get(),
                BatteryTelescopeBlockEntity::serverTick);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                  InteractionHand hand, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.sidedSuccess(true);
        if (!(player instanceof ServerPlayer sp) || !(level instanceof ServerLevel sl)) {
            return InteractionResult.FAIL;
        }
        BlockEntity be = level.getBlockEntity(pos);
        if (!(be instanceof BatteryTelescopeBlockEntity tel)) return InteractionResult.FAIL;

        if (!tel.tryOccupy(sp.getUUID())) {
            sp.displayClientMessage(Component.literal("§c炮队镜正在被其他玩家使用"), true);
            return InteractionResult.FAIL;
        }

        BlockPos ctrl = BatteryTelescopeBridge.tryClaim(sp, sl, pos);
        if (ctrl == null) {
            tel.release(sp.getUUID());
            sp.displayClientMessage(Component.literal("§e需要自己为 host 的运行中视线火控，且附近有链接炮"), true);
            return InteractionResult.FAIL;
        }

        float facingYaw = state.getValue(FACING).toYRot();
        // VS：方块朝向是船坞系，转成世界 yaw 给客户端初始镜头
        Object ship = com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipManagingPos(sl, pos);
        if (ship == null) ship = com.yourname.radaraddon.vs2.VSCompat.getShipAt(sl, pos);
        if (ship != null) {
            net.minecraft.world.phys.Vec3 local = new net.minecraft.world.phys.Vec3(
                    state.getValue(FACING).getStepX(), 0, state.getValue(FACING).getStepZ());
            net.minecraft.world.phys.Vec3 world =
                    com.yourname.radaraddon.vs2.VS2ReflectionHelper.transformDirectionToWorld(ship, local);
            if (world != null && world.lengthSqr() > 1e-8) {
                facingYaw = (float) Math.toDegrees(Math.atan2(-world.x, world.z));
            }
        }
        BatteryTelescopeBridge.Claim claim = BatteryTelescopeBridge.claimForPlayer(sp.getUUID());
        java.util.List<Integer> guns = new java.util.ArrayList<>();
        int selected = 0;
        if (claim != null) {
            selected = claim.bankIndex();
            for (BatteryTelescopeBridge.BankInfo b : BatteryTelescopeBridge.bankInfos(sl, claim)) {
                guns.add(b.gunCount());
            }
        }
        BatteryTelescopeBridge.LoadoutVote sync = BatteryTelescopeBridge.majorityLoadout(sl, ctrl);
        RadarAddonNetwork.sendToClient(sp, new EnterBatteryTelescopePacket(
                pos, ctrl, facingYaw, 0f, tel.getRangeZero(),
                sync.charge(), sync.gravity(), sync.drag(), sync.quadratic(), sync.label(), sync.votes(),
                guns, selected));
        String tip = guns.size() > 1
                ? "§a进入炮队镜 · " + guns.size() + " 个炮组 · 数字键 1–" + guns.size() + " 切换"
                : "§a进入炮队镜 · 整链齐转";
        sp.displayClientMessage(Component.literal(tip), true);
        return InteractionResult.SUCCESS;
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
        if (!state.is(newState.getBlock()) && !level.isClientSide) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof BatteryTelescopeBlockEntity tel) {
                tel.forceKick();
            }
            BatteryTelescopeBridge.releaseTelescope(level, pos);
        }
        super.onRemove(state, level, pos, newState, isMoving);
    }
}

package com.yourname.radaraddon.console;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * 竖板 / 斜台面板（TK-007 1.1）：FACING 水平四向 = 面法线，朝放置者。
 * 台面见 {@link ConsoleDeskPanelBlock}。面板没有 ticker（TK-007 不变量 1）。
 * <p>D1：放置判定 / 成员重算钩子（{@link ConsoleBlockRules}）。D2a：Shift+空手拆部件（{@link #use}）、
 * 拆面板掉部件（{@link #onRemove}）、斜台 4 级台阶碰撞箱（与 {@link ConsoleHit} 的 30° 投影配套）。
 */
public class ConsolePanelBlock extends BaseEntityBlock {

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    /** 斜台阶梯：4 级，每级 4 px；第 i 级前沿按 30° 面在该级中点高度的后退量取整 px（1,3,6,8）。 */
    private static final int[] SLANT_SETBACK_PX = {1, 3, 6, 8};
    private static final VoxelShape[] SLANT_SHAPES = new VoxelShape[4];

    static {
        for (Direction d : Direction.Plane.HORIZONTAL) SLANT_SHAPES[d.get2DDataValue()] = buildSlant(d);
    }

    private final ConsolePanelKind kind;

    public ConsolePanelBlock(ConsolePanelKind kind) {
        super(Properties.of().mapColor(MapColor.COLOR_GRAY).strength(2.0F, 6.0F).sound(SoundType.METAL).noOcclusion());
        this.kind = kind;
        registerDefaultState(defaultState(stateDefinition.any()));
    }

    protected BlockState defaultState(BlockState any) {
        return any.setValue(FACING, Direction.NORTH);
    }

    public ConsolePanelKind kind() {
        return kind;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING);
    }

    /** 面法线：竖板/斜台 = FACING，台面 = UP。斜台的 30° 倾角由 {@link #kind()} 表示。 */
    public static Direction normal(BlockState state) {
        if (state.getBlock() instanceof ConsoleDeskPanelBlock) return Direction.UP;
        return state.hasProperty(FACING) ? state.getValue(FACING) : Direction.NORTH;
    }

    /** 面向面板时画面的"上"：竖板/斜台 = UP，台面 = ORIENTATION。 */
    public static Direction up(BlockState state) {
        if (state.getBlock() instanceof ConsoleDeskPanelBlock) {
            return state.getValue(ConsoleDeskPanelBlock.ORIENTATION);
        }
        return Direction.UP;
    }

    /** 方块状态 → 面板面坐标系（{@link ConsoleHit} / 渲染 / 服务端距离判定共用）。 */
    public static ConsoleFaceFrame frameOf(BlockState state) {
        ConsolePanelKind k = state.getBlock() instanceof ConsolePanelBlock b ? b.kind : ConsolePanelKind.WALL;
        Direction facing = state.hasProperty(FACING) ? state.getValue(FACING) : Direction.NORTH;
        return ConsoleFaceFrame.of(k, facing, up(state));
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        if (!ConsoleBlockRules.mayPlace(ctx, ConsoleNodeKind.PANEL)) return null;
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rot) {
        return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        if (kind != ConsolePanelKind.SLANT) return Shapes.block();
        return SLANT_SHAPES[state.getValue(FACING).get2DDataValue()];
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ConsolePanelBlockEntity(pos, state);
    }

    /**
     * 空手右键：Shift = 拆下命中格的部件（掉落为物品，创造也掉落，TK-007 §1.5）；不 Shift = 交给客户端的
     * {@code ConsoleClientInteract}（它取消事件并发 {@link ConsoleActPacket}），服务端这里 PASS。
     * 手持部件物品走 {@link ConsolePartItem#useOn}。
     */
    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!player.getItemInHand(hand).isEmpty()) return InteractionResult.PASS;
        if (!player.isShiftKeyDown()) return InteractionResult.PASS;
        if (!(level.getBlockEntity(pos) instanceof ConsolePanelBlockEntity panel)) return InteractionResult.PASS;
        Vec3 loc = hit.getLocation();
        ConsoleHit h = ConsoleHit.of(panel.frame(), hit.getDirection(),
                loc.x - pos.getX(), loc.y - pos.getY(), loc.z - pos.getZ());
        if (h == null || panel.parts().at(h.cx, h.cy) == null) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(level instanceof ServerLevel sl)) return InteractionResult.PASS;
        ConsolePart removed = panel.parts().remove(h.cx, h.cy);
        if (removed == null) return InteractionResult.PASS;
        panel.lease().releaseCell(removed.cell);
        ConsoleCables.onPartRemoved(sl, panel, removed);
        panel.partsChanged();
        ConsolePartItem.drop(sl, pos, panel.frame(), removed);
        return InteractionResult.CONSUME;
    }

    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (!old.is(state.getBlock())) ConsoleBlockRules.placed(level, pos);
    }

    /** 拆面板：部件掉落为物品（D2a），再让连通核心重算成员（D1）；线缆去留是核心/D2b 的事。 */
    @Override
    @SuppressWarnings("deprecation")
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moving) {
        if (state.is(now.getBlock())) {
            super.onRemove(state, level, pos, now, moving);
            return;
        }
        BlockPos core = null;
        if (level.getBlockEntity(pos) instanceof ConsolePanelBlockEntity panel) {
            core = panel.corePos();
            if (level instanceof ServerLevel sl) {
                for (ConsolePart p : List.copyOf(panel.parts().list())) ConsolePartItem.drop(sl, pos, panel.frame(), p);
                panel.parts().clear();
            }
        }
        super.onRemove(state, level, pos, now, moving);
        ConsoleBlockRules.removed(level, pos, core);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, List<Component> out, TooltipFlag flag) {
        out.add(Component.translatable("console.radaraddon.panel_hint"));
    }

    private static VoxelShape buildSlant(Direction facing) {
        VoxelShape shape = Shapes.empty();
        for (int i = 0; i < 4; i++) {
            double y0 = i * 4 / 16.0, y1 = (i + 1) * 4 / 16.0;
            double front = SLANT_SETBACK_PX[i] / 16.0; // 距正面
            double x0 = 0, x1 = 1, z0 = 0, z1 = 1;
            switch (facing) {
                case NORTH: z0 = front; break;
                case SOUTH: z1 = 1 - front; break;
                case WEST: x0 = front; break;
                case EAST: x1 = 1 - front; break;
                default: break;
            }
            shape = Shapes.or(shape, Shapes.box(x0, y0, z0, x1, y1, z1));
        }
        return shape.optimize();
    }
}

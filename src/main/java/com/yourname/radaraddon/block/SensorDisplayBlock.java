package com.yourname.radaraddon.block;

import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.SensorDisplayBlockEntity;
import com.yourname.radaraddon.display.SensorDisplayAssembler;
import com.yourname.radaraddon.display.SensorDisplayLinker;
import com.yourname.radaraddon.display.SensorDisplayMode;
import com.yourname.radaraddon.network.BindSensorDisplayPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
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
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * 传感器墙屏 / 平躺屏：
 * <ul>
 *   <li>点哪面放哪面：点地→朝上平躺，点顶→朝下，点墙→竖屏</li>
 *   <li>相邻同朝向 → 自动拼墙（平躺时朝向一致才拼）</li>
 *   <li>潜行+右键 → 拆墙 / 拼墙 / 解绑</li>
 *   <li>左键挖掉 → 直接移除该格</li>
 * </ul>
 */
public class SensorDisplayBlock extends BaseEntityBlock implements IWrenchable {

    /** 屏幕朝外法线（含 UP/DOWN 平躺） */
    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    /** 平躺时画面「上」的水平方向；竖屏固定 NORTH（不参与拼墙） */
    public static final DirectionProperty ORIENTATION =
            DirectionProperty.create("orientation", Direction.Plane.HORIZONTAL);
    public static final BooleanProperty MULTIBLOCK = BooleanProperty.create("multiblock");
    /** 格内前后：0=靠外表面，7=靠内表面。每档 2px。 */
    public static final IntegerProperty INSET = IntegerProperty.create("inset", 0, 7);
    public static final int INSET_MAX = 7;
    public static final int INSET_STEP = 2;

    /** 客户端：待绑定的显示器（点屏后点传感器） */
    public static BlockPos pendingBindClient = null;
    public static long pendingBindUntilMs = 0L;

    public SensorDisplayBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(ORIENTATION, Direction.NORTH)
                .setValue(MULTIBLOCK, false)
                .setValue(INSET, 0));
    }

    /** HUD 玻璃屏：只绑机载雷达、半透明 PPI。 */
    public boolean isHudGlass() {
        return false;
    }

    public static boolean isHudGlass(BlockState state) {
        return state.getBlock() instanceof SensorDisplayBlock b && b.isHudGlass();
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, ORIENTATION, MULTIBLOCK, INSET);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction face = ctx.getClickedFace();
        Direction orientation = Direction.NORTH;
        if (face.getAxis().isVertical()) {
            // 优先继承邻屏 orientation，避免转身放置导致无法拼大墙
            orientation = inheritFlatOrientation(ctx.getLevel(), ctx.getClickedPos(), face, this)
                    .orElse(ctx.getHorizontalDirection());
        }
        return defaultBlockState()
                .setValue(FACING, face)
                .setValue(ORIENTATION, orientation);
    }

    private static java.util.Optional<Direction> inheritFlatOrientation(
            net.minecraft.world.level.LevelReader level, BlockPos placePos, Direction facing, Block type) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockState n = level.getBlockState(placePos.relative(d));
            if (n.getBlock() == type
                    && n.hasProperty(FACING) && n.getValue(FACING) == facing
                    && n.hasProperty(ORIENTATION)) {
                return java.util.Optional.of(n.getValue(ORIENTATION));
            }
        }
        return java.util.Optional.empty();
    }

    @Override
    public BlockState rotate(BlockState state, net.minecraft.world.level.block.Rotation rot) {
        return state
                .setValue(FACING, rot.rotate(state.getValue(FACING)))
                .setValue(ORIENTATION, rot.rotate(state.getValue(ORIENTATION)));
    }

    @Override
    public BlockState mirror(BlockState state, net.minecraft.world.level.block.Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    public static int insetOf(BlockState state) {
        return state != null && state.hasProperty(INSET) ? state.getValue(INSET) : 0;
    }

    public static int insetPx(BlockState state) {
        return insetOf(state) * INSET_STEP;
    }

    public static VoxelShape panelShape(BlockState state) {
        return panelShape(state, 2.0);
    }

    public static VoxelShape panelShape(BlockState state, double thickPx) {
        Direction facing = state.hasProperty(FACING) ? state.getValue(FACING) : Direction.NORTH;
        double a = insetPx(state);
        double b = Math.min(16.0, a + thickPx);
        return switch (facing) {
            case SOUTH -> Block.box(0, 0, 16.0 - b, 16, 16, 16.0 - a);
            case WEST -> Block.box(a, 0, 0, b, 16, 16);
            case EAST -> Block.box(16.0 - b, 0, 0, 16.0 - a, 16, 16);
            case UP -> Block.box(0, 16.0 - b, 0, 16, 16.0 - a, 16);
            case DOWN -> Block.box(0, a, 0, 16, b, 16);
            default -> Block.box(0, 0, a, 16, 16, b);
        };
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return panelShape(state);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return panelShape(state);
    }

    @Override
    public VoxelShape getVisualShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return panelShape(state);
    }

    @Override
    public VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return Shapes.empty();
    }

    @Override
    public float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        if (SensorDisplayWrench.held(player)) return 0.0F;
        return super.getDestroyProgress(state, player, level, pos);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.literal("扳手右键旋转 · 左键前后微调").withStyle(ChatFormatting.GRAY));
    }

    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext ctx) {
        Level level = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos();
        Player player = ctx.getPlayer();
        if (player != null && player.isShiftKeyDown()) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) return InteractionResult.SUCCESS;
        BlockEntity be = level.getBlockEntity(pos);
        if (be instanceof SensorDisplayBlockEntity display) {
            SensorDisplayBlockEntity master = display.resolveMaster();
            if (master == null) master = display;
            if (isPartOfWall(state, display, master)) {
                Direction facing = state.hasProperty(FACING) ? state.getValue(FACING) : null;
                Direction orientation = state.hasProperty(ORIENTATION) ? state.getValue(ORIENTATION) : null;
                SensorDisplayAssembler.disassemble(level, pos, facing, orientation, null);
                state = level.getBlockState(pos);
                if (!(state.getBlock() instanceof SensorDisplayBlock)) {
                    return InteractionResult.SUCCESS;
                }
            }
        }
        Direction next = nextFacing(state.getValue(FACING));
        BlockState rotated = state.setValue(FACING, next);
        if (next.getAxis().isVertical() && player != null) {
            rotated = rotated.setValue(ORIENTATION, player.getDirection());
        }
        level.setBlock(pos, rotated, 3);
        playRotateSound(level, pos);
        if (player instanceof ServerPlayer sp) {
            sp.displayClientMessage(Component.literal("§a已旋转 §f" + next.getName()), true);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public InteractionResult onSneakWrenched(BlockState state, UseOnContext ctx) {
        Player player = ctx.getPlayer();
        if (player == null) return InteractionResult.PASS;
        BlockHitResult hit = new BlockHitResult(ctx.getClickLocation(), ctx.getClickedFace(),
                ctx.getClickedPos(), false);
        return use(state, ctx.getLevel(), ctx.getClickedPos(), player, ctx.getHand(), hit);
    }

    private static Direction nextFacing(Direction facing) {
        return switch (facing) {
            case NORTH -> Direction.EAST;
            case EAST -> Direction.SOUTH;
            case SOUTH -> Direction.WEST;
            case WEST -> Direction.UP;
            case UP -> Direction.DOWN;
            case DOWN -> Direction.NORTH;
        };
    }

    @Override
    public boolean useShapeForLightOcclusion(BlockState state) {
        return true;
    }

    @Override
    public boolean skipRendering(BlockState state, BlockState adjacent, Direction side) {
        if (adjacent.getBlock() instanceof SensorDisplayBlock
                && !(adjacent.getBlock() instanceof HudDisplayBlock)
                && adjacent.hasProperty(FACING)
                && adjacent.getValue(FACING) == state.getValue(FACING)
                && insetOf(adjacent) == insetOf(state)
                && side.getAxis() != state.getValue(FACING).getAxis()) {
            return true;
        }
        return super.skipRendering(state, adjacent, side);
    }

    @Override
    public boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
    }

    @Override
    public float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
        return 1.0F;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SensorDisplayBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide) return null;
        return createTickerHelper(type, RadarAddonMod.SENSOR_DISPLAY_ENTITY.get(), SensorDisplayBlockEntity::serverTick);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level.isClientSide) return;
        if (SensorDisplayAssembler.assemble(level, pos) && placer instanceof ServerPlayer sp) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof SensorDisplayBlockEntity d) {
                SensorDisplayBlockEntity m = d.resolveMaster();
                if (m != null && (m.getWidth() > 1 || m.getHeight() > 1)) {
                    sp.displayClientMessage(Component.literal(
                            "§a已拼成 " + m.getWidth() + "×" + m.getHeight()
                                    + " §7｜ 拆开：§e潜行+右键"), true);
                }
            }
        }
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                  InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        // 非潜行扳手交给 IWrenchable.onWrenched，避免未绑定时抢成「待绑定」
        if (SensorDisplayWrench.held(player) && !player.isShiftKeyDown()) {
            return InteractionResult.PASS;
        }

        BlockEntity be = level.getBlockEntity(pos);
        if (!(be instanceof SensorDisplayBlockEntity display)) return InteractionResult.PASS;
        SensorDisplayBlockEntity master = display.resolveMaster();
        if (master == null) master = display;
        boolean bound = master.getSourcePos() != null || master.getPeriscopePos() != null;

        if (level.isClientSide) {
            if (player.isShiftKeyDown()) {
                // 潜行组/拆：允许一次挥手反馈
                pendingBindClient = null;
                return InteractionResult.SUCCESS;
            }
            if (bound) {
                // 已绑定：屏上交互由客户端 PPI 事件处理，勿 SUCCESS（否则狂挥手）
                pendingBindClient = null;
                return InteractionResult.PASS;
            }
            pendingBindClient = pos.immutable();
            pendingBindUntilMs = System.currentTimeMillis() + 12000L;
            return InteractionResult.SUCCESS;
        }

        if (!(player instanceof ServerPlayer sp)) return InteractionResult.PASS;

        // —— 潜行：多块→拆开；单块有邻居→拼墙；已绑定→解绑 ——
        if (player.isShiftKeyDown()) {
            if (isPartOfWall(state, display, master)) {
                int w = Math.max(1, master.getWidth());
                int h = Math.max(1, master.getHeight());
                Direction facing = state.hasProperty(FACING) ? state.getValue(FACING) : null;
                Direction orientation = state.hasProperty(ORIENTATION) ? state.getValue(ORIENTATION) : null;
                SensorDisplayAssembler.disassemble(level, pos, facing, orientation, null);
                sp.displayClientMessage(Component.literal(
                        "§e已拆开 " + w + "×" + h + " §7｜ 左键可挖掉"), true);
                return InteractionResult.SUCCESS;
            }
            if (SensorDisplayAssembler.assemble(level, pos)) {
                SensorDisplayBlockEntity m = display.resolveMaster();
                if (m != null && (m.getWidth() > 1 || m.getHeight() > 1)) {
                    sp.displayClientMessage(Component.literal(
                            "§a已拼成 " + m.getWidth() + "×" + m.getHeight()
                                    + " §7｜ 拆开：§e潜行+右键"), true);
                    return InteractionResult.SUCCESS;
                }
            }
            if (bound) {
                SensorDisplayLinker.unbind(master);
                sp.displayClientMessage(Component.literal(
                        "§e已解绑传感器 §7｜ 相邻屏可潜行右键再拼"), true);
                return InteractionResult.SUCCESS;
            }
            sp.displayClientMessage(Component.literal(
                    "§7相邻放置会自动拼墙；潜行+右键 = 拆/拼/解绑"), true);
            return InteractionResult.SUCCESS;
        }

        if (bound) {
            // 已绑定：服务端放行，避免与屏上拖窗/PPI 冲突
            return InteractionResult.PASS;
        }

        // 未绑定：以船为单位扫描本船雷达/潜望并绑定
        String summary = SensorDisplayLinker.bindShipAndPush(sp, master);
        if (summary != null) {
            sp.displayClientMessage(Component.literal(
                    "§a已绑定本船 §f" + summary
                            + " §7｜ 右 MODE 切模式 §7｜ 潜行右键拆拼"), true);
            return InteractionResult.SUCCESS;
        }

        BlockPos sensor = SensorDisplayLinker.findBestSensor(level, player, master.getBlockPos());
        if (sensor != null) {
            SensorDisplayLinker.bindAndPush(sp, master, sensor);
            sp.displayClientMessage(Component.literal(
                    "§a已绑定 " + SensorDisplayLinker.sensorLabel(level, sensor)
                            + " §7｜ 潜行右键拆拼"), true);
            return InteractionResult.SUCCESS;
        }

        sp.displayClientMessage(Component.literal(isHudGlass()
                ? "§e附近/本船无机载雷达 §7｜ 左键挖掉"
                : "§e附近/本船无雷达·声纳·潜望 §7｜ 左键挖掉"), true);
        return InteractionResult.SUCCESS;
    }

    /** 左键挖掘：拆开同墙其余屏，本格交给原版挖掉（禁止在挖掘过程中对本格 setBlock） */
    @Override
    public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide) {
            SensorDisplayAssembler.breakPanel(level, pos, state);
        }
        super.playerWillDestroy(level, pos, state, player);
    }

    /** 是否属于已拼好的多块墙（点任意一块都能拆） */
    private static boolean isPartOfWall(BlockState state, SensorDisplayBlockEntity display,
                                        SensorDisplayBlockEntity master) {
        if (state.hasProperty(MULTIBLOCK) && state.getValue(MULTIBLOCK)) return true;
        if (!display.isMaster()) return true;
        return master.getWidth() > 1 || master.getHeight() > 1;
    }

    /** 客户端点到传感器时调用 */
    public static boolean tryClientBindToSensor(BlockPos sensorPos) {
        if (pendingBindClient == null) return false;
        if (System.currentTimeMillis() > pendingBindUntilMs) {
            pendingBindClient = null;
            return false;
        }
        BlockPos display = pendingBindClient;
        pendingBindClient = null;
        RadarAddonNetwork.sendToServer(new BindSensorDisplayPacket(display, sensorPos, SensorDisplayMode.AUTO));
        return true;
    }

    private static String modeLabel(String raw) {
        return switch (raw) {
            case "auto" -> "自动";
            case "search" -> "搜索";
            case "sonar" -> "声纳";
            case "tracking" -> "跟踪";
            case "airborne" -> "机载";
            case "split" -> "分屏";
            default -> raw;
        };
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
        // 爆炸等非玩家破坏也可能走到这里；跳过对本格 setBlock，避免幽灵复现
        if (!state.is(newState.getBlock()) && !level.isClientSide) {
            SensorDisplayAssembler.breakPanel(level, pos, state);
        }
        super.onRemove(state, level, pos, newState, isMoving);
    }
}

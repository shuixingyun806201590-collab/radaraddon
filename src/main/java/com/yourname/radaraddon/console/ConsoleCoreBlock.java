package com.yourname.radaraddon.console;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.item.ItemEntity;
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
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.network.NetworkHooks;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 操作台核心（TK-007 1.1/1.3/1.5）：唯一 tick 源；右键开"核心面板"（天线页 + 诊断，不含雷达操作）。
 * 拆下时掉落物带着线缆与布局快照（类似潜影盒），放回原处由 BlockItem 写回 BE。
 */
public class ConsoleCoreBlock extends BaseEntityBlock {

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    /** 掉落物上携带数据的键（原版 BlockItem 放置时写回 BE）。 */
    public static final String ITEM_TAG = "BlockEntityTag";

    public ConsoleCoreBlock() {
        super(Properties.of().strength(3.0F, 6.0F).sound(SoundType.METAL));
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        if (!ConsoleBlockRules.mayPlace(ctx, ConsoleNodeKind.CORE)) return null;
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
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ConsoleCoreBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        // 客户端只按包 7 镜像转碟（同 SearchRadarBlock：船坞方块包发不出去），雷达机与图求值只在服务端
        return level.isClientSide
                ? createTickerHelper(type, ConsoleContent.CORE_ENTITY, (l, p, s, be) -> {
                    if (!ConsoleFcStare.drive(l, be)) be.radar().clientDrive(l);
                })
                : createTickerHelper(type, ConsoleContent.CORE_ENTITY, ConsoleCoreBlockEntity::serverTick);
    }

    /** 手持 {@code radaraddon:console_*} 物品（部件/线缆/剪线钳，D2a/D2b）时让给物品自己处理。 */
    static boolean consoleTool(ItemStack held) {
        if (held.isEmpty()) return false;
        var id = ForgeRegistries.ITEMS.getKey(held.getItem());
        return id != null && "radaraddon".equals(id.getNamespace()) && id.getPath().startsWith("console_");
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
                                 BlockHitResult hit) {
        if (consoleTool(player.getItemInHand(hand))) return InteractionResult.PASS;
        if (!level.isClientSide && player instanceof ServerPlayer sp && VsPhysics.isLiveLevel(level)
                && level.getBlockEntity(pos) instanceof ConsoleCoreBlockEntity core) {
            NetworkHooks.openScreen(sp, new SimpleMenuProvider(
                    (id, inv, p) -> new ConsoleCoreMenu(id, inv, pos, core.panelCount(), core.frameCount(),
                            core.members().size(), core.cableCount(), core.conflicted(), !core.layout().isEmpty()),
                    Component.translatable("block.radaraddon.console_core")), buf -> {
                buf.writeBlockPos(pos);
                buf.writeVarInt(core.panelCount());
                buf.writeVarInt(core.frameCount());
                buf.writeVarInt(core.members().size());
                buf.writeVarInt(core.cableCount());
                buf.writeBoolean(core.conflicted());
                buf.writeBoolean(!core.layout().isEmpty());
            });
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (!old.is(state.getBlock())) ConsoleBlockRules.placed(level, pos);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moving) {
        if (!state.is(now.getBlock()) && level instanceof ServerLevel sl
                && level.getBlockEntity(pos) instanceof ConsoleCoreBlockEntity core) {
            core.onBroken(sl);
        }
        super.onRemove(state, level, pos, now, moving);
        if (!state.is(now.getBlock())) ConsoleBlockRules.removed(level, pos, null);
    }

    /** 生存/爆炸：战利品表给出核心物品，这里把携带数据写上。 */
    @Override
    @SuppressWarnings("deprecation")
    public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        List<ItemStack> drops = super.getDrops(state, params);
        BlockEntity be = params.getOptionalParameter(LootContextParams.BLOCK_ENTITY);
        if (be instanceof ConsoleCoreBlockEntity core) {
            for (ItemStack s : drops) {
                if (s.is(asItem())) writeCarried(s, core);
            }
        }
        return drops;
    }

    /** 创造模式不走战利品表：有数据就像潜影盒一样主动掉一个带数据的核心。拆前提示线数。 */
    @Override
    public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof ConsoleCoreBlockEntity core) {
            if (core.cableCount() > 0) {
                player.sendSystemMessage(Component.translatable("console.warn.core_cables", core.cableCount()));
            }
            if (player.isCreative() && core.carriedData() != null) {
                ItemStack stack = new ItemStack(this);
                writeCarried(stack, core);
                ItemEntity drop = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, stack);
                drop.setDefaultPickUpDelay();
                level.addFreshEntity(drop);
            }
        }
        super.playerWillDestroy(level, pos, state, player);
    }

    static void writeCarried(ItemStack stack, ConsoleCoreBlockEntity core) {
        CompoundTag data = core.carriedData();
        if (data != null) stack.getOrCreateTag().put(ITEM_TAG, data);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, List<Component> out, TooltipFlag flag) {
        out.add(Component.translatable("console.radaraddon.core_hint"));
        CompoundTag tag = stack.getTagElement(ITEM_TAG);
        if (tag != null) {
            int blocks = tag.getCompound("Layout").getList("Blocks", 10).size();
            int cables = tag.getList("Cables", 10).size();
            out.add(Component.translatable("console.radaraddon.core_carried", blocks, cables));
        }
    }
}

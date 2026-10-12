package com.yourname.radaraddon.block;

import com.yourname.radaraddon.block.entity.SensorDisplayBlockEntity;
import com.yourname.radaraddon.display.SensorDisplayLinker;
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
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 座舱 HUD 组合玻璃：薄透光面板，只显示姿态/速度/高度/目标框，对准时不抢键。
 * 潜行才可选中（拆/绑）；放置时自动绑本船机载雷达。
 */
public class HudDisplayBlock extends SensorDisplayBlock {

    public HudDisplayBlock(Properties properties) {
        super(properties);
    }

    @Override
    public boolean isHudGlass() {
        return true;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        if (ctx instanceof EntityCollisionContext ecc && ecc.getEntity() instanceof Player p
                && !p.isShiftKeyDown()) {
            return Shapes.empty();
        }
        return panelShape(state, 1.5);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return panelShape(state, 1.5);
    }

    @Override
    public VoxelShape getVisualShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return Shapes.empty();
    }

    @Override
    public VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return Shapes.empty();
    }

    @Override
    public boolean skipRendering(BlockState state, BlockState adjacent, Direction side) {
        if (adjacent.getBlock() instanceof HudDisplayBlock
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

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level.isClientSide || !(placer instanceof ServerPlayer sp)) return;
        BlockEntity be = level.getBlockEntity(pos);
        if (!(be instanceof SensorDisplayBlockEntity display)) return;
        SensorDisplayBlockEntity master = display.resolveMaster();
        if (master == null) master = display;
        if (master.getSourcePos() != null) return;
        String summary = SensorDisplayLinker.bindShipAndPush(sp, master);
        if (summary != null) {
            sp.displayClientMessage(Component.literal(
                    "§aHUD 已绑本船 §f" + summary + " §7｜ 潜行右键拆/解绑"), true);
        }
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                  InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!player.isShiftKeyDown()) return InteractionResult.PASS;

        BlockEntity be = level.getBlockEntity(pos);
        if (!(be instanceof SensorDisplayBlockEntity display)) return InteractionResult.PASS;
        SensorDisplayBlockEntity master = display.resolveMaster();
        if (master == null) master = display;
        boolean bound = master.getSourcePos() != null || master.getPeriscopePos() != null;

        if (level.isClientSide) {
            if (!bound) {
                pendingBindClient = pos.immutable();
                pendingBindUntilMs = System.currentTimeMillis() + 12000L;
            }
            return InteractionResult.SUCCESS;
        }

        if (!bound && player instanceof ServerPlayer sp) {
            String summary = SensorDisplayLinker.bindShipAndPush(sp, master);
            if (summary != null) {
                sp.displayClientMessage(Component.literal(
                        "§a已绑定本船 §f" + summary + " §7｜ 潜行右键拆/解绑"), true);
                return InteractionResult.SUCCESS;
            }
        }
        return super.use(state, level, pos, player, hand, hit);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.radaraddon.hud_display").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("扳手右键旋转 · 左键前后微调").withStyle(ChatFormatting.DARK_GRAY));
    }
}

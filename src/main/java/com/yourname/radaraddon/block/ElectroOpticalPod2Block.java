package com.yourname.radaraddon.block;

import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 新光电吊舱（面包 electroopticalpod_2）。
 * 镜头在光学头；外壳不随瞄准转，相机沿瞄准方向推出。
 * 扳手点面推移视觉位置；碰撞仍在原格。
 */
public class ElectroOpticalPod2Block extends LaserTargetingPodBlock implements IWrenchable {

    public ElectroOpticalPod2Block(BlockBehaviour.Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        if (SensorDisplayWrench.held(player)) {
            return InteractionResult.PASS;
        }
        return super.use(state, level, pos, player, hand, hit);
    }

    @Override
    public float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        if (SensorDisplayWrench.held(player)) return 0.0F;
        return super.getDestroyProgress(state, player, level, pos);
    }

    @Override
    public BlockState getRotatedBlockState(BlockState originalState, Direction targetedFace) {
        return originalState;
    }

    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext ctx) {
        return nudge(ctx);
    }

    static boolean applyNudge(Level level, BlockPos pos, Direction face, Player player) {
        if (level == null || pos == null || face == null) return false;
        if (!(level.getBlockEntity(pos) instanceof LaserTargetingPodBlockEntity pod)) return false;
        if (!pod.nudgeToward(face)) return false;
        if (player != null) {
            player.displayClientMessage(Component.literal(pod.shiftHud(level.getBlockState(pos))), true);
        }
        return true;
    }

    private InteractionResult nudge(UseOnContext ctx) {
        if (ctx.getPlayer() != null && ctx.getPlayer().isShiftKeyDown()) {
            return InteractionResult.PASS;
        }
        Level level = ctx.getLevel();
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (applyNudge(level, ctx.getClickedPos(), ctx.getClickedFace(), ctx.getPlayer())) {
            playRotateSound(level, ctx.getClickedPos());
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("block.radaraddon.electroopticalpod_2.tooltip")
                .withStyle(ChatFormatting.GREEN));
        tooltip.add(Component.translatable("block.radaraddon.electroopticalpod_2.wrench")
                .withStyle(ChatFormatting.GRAY));
    }
}

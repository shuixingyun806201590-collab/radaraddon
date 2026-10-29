package com.yourname.radaraddon.console;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import org.jetbrains.annotations.Nullable;

/**
 * 线缆物品 {@code console_cable}（TK-007 §3.4）：右键端口 A → 右键端口 B 建线；Shift 右键取消；30 s 无第二点自动取消。
 * 一种物品，颜色由连接后的信号类型决定；创造模式不消耗。走 vanilla {@code useOn}，不需要 C2S 包。
 */
public final class ConsoleCableItem extends Item {

    public ConsoleCableItem() {
        super(new Properties());
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        Player player = ctx.getPlayer();
        if (player == null) return InteractionResult.PASS;
        BlockPos pos = ctx.getClickedPos();
        if (player.isShiftKeyDown()) {
            if (level instanceof ServerLevel && player instanceof ServerPlayer sp) ConsoleCables.cancel(sp);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (!(ConsoleWorld.panel(level, pos) != null || ConsoleWorld.core(level, pos) != null)) return InteractionResult.PASS;
        Vec3 loc = ctx.getClickLocation();
        if (level.isClientSide) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                    com.yourname.radaraddon.client.console.ConsoleClientCable.noteClick(level, pos, ctx.getClickedFace(), loc));
            return InteractionResult.SUCCESS;
        }
        if (!(level instanceof ServerLevel sl) || !(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
        return ConsoleCables.clickPort(sl, sp, pos, ctx.getClickedFace(), loc) ? InteractionResult.CONSUME : InteractionResult.PASS;
    }

    /** 右键空气：Shift 取消已选端口。 */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isShiftKeyDown()) {
            if (level instanceof ServerLevel && player instanceof ServerPlayer sp) ConsoleCables.cancel(sp);
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
        return InteractionResultHolder.pass(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> out, TooltipFlag flag) {
        out.add(Component.translatable("console.radaraddon.cable_hint"));
        out.add(Component.translatable("console.radaraddon.cable_hint2"));
    }
}

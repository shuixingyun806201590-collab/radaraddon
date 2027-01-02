package com.yourname.radaraddon.item;

import com.yourname.radaraddon.cannon.CannonScopeAim;
import com.yourname.radaraddon.cannon.CannonScopeSettings;
import com.yourname.radaraddon.cannon.ModernCannonScopeBind;
import com.yourname.radaraddon.cannon.ModernCannonScopeOps;
import com.yourname.radaraddon.network.SafeClientDispatch;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 现代炮镜：右键炮座绑定（不消耗）；短按进镜；长按/潜行开镜头 GUI。
 */
public class ModernCannonScopeItem extends BlockItem {

    public static final int LONG_PRESS_TICKS = 12;

    public ModernCannonScopeItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos();
        Player player = ctx.getPlayer();
        if (player == null) return InteractionResult.PASS;
        var ring = com.yourname.radaraddon.turret.TurretRingBlock.resolveMaster(level, pos);
        BlockPos station = ring == null && !CannonScopeAim.isScopeMount(com.yourname.radaraddon.world.ExistingBlockEntities.get(level,pos)) ? com.yourname.radaraddon.rcws.RcwsStationOpener.findNear(level, pos) : null;
        if (station != null) {
            if (level.isClientSide) return InteractionResult.SUCCESS;
            if (!(level instanceof ServerLevel sl) || !(player instanceof ServerPlayer sp)) return InteractionResult.FAIL;
            ModernCannonScopeOps.bind(sp,sl,station,ctx.getItemInHand());
            com.yourname.radaraddon.rcws.RcwsStationOpener.markBound(sp);
            sp.displayClientMessage(Component.literal("已绑定遥控武器站"), true);
            return InteractionResult.CONSUME;
        }
        BlockPos targetPos = ring != null ? ring.getBlockPos() : pos;
        if (ring == null && !CannonScopeAim.isScopeMount(com.yourname.radaraddon.world.ExistingBlockEntities.get(level, targetPos))) {
            return super.useOn(ctx);
        }
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(level instanceof ServerLevel sl) || !(player instanceof ServerPlayer sp)) return InteractionResult.FAIL;
        ModernCannonScopeOps.bind(sp, sl, targetPos, ctx.getItemInHand());
        return InteractionResult.CONSUME;
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        return 72000;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.NONE;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isShiftKeyDown()) {
            if (level.isClientSide) {
                SafeClientDispatch.run("com.yourname.radaraddon.client.ItemClientHooks",
                        "openModernCannonScopeConfig", InteractionHand.class, hand);
            }
            return InteractionResultHolder.consume(stack);
        }
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int remainingUseDuration) {
        if (!level.isClientSide) return;
        int used = getUseDuration(stack) - remainingUseDuration;
        if (used == LONG_PRESS_TICKS && entity instanceof Player) {
            InteractionHand hand = entity.getUsedItemHand();
            SafeClientDispatch.run("com.yourname.radaraddon.client.ItemClientHooks",
                    "openModernCannonScopeConfig", InteractionHand.class, hand);
        }
    }

    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity entity, int timeLeft) {
        if (level.isClientSide || !(entity instanceof ServerPlayer sp) || !(level instanceof ServerLevel sl)) return;
        int used = getUseDuration(stack) - timeLeft;
        if (used >= LONG_PRESS_TICKS) return;
        ModernCannonScopeOps.tryEnter(sp, sl, stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
        CannonScopeSettings.Data d = ModernCannonScopeBind.magOrDefault(stack);
        tip.add(Component.translatable("tooltip.radaraddon.cannonscope_modern.0"));
        tip.add(Component.translatable("tooltip.radaraddon.cannonscope_modern.1"));
        tip.add(Component.translatable("tooltip.radaraddon.cannonscope_modern.2"));
        if (ModernCannonScopeBind.isBound(stack)) {
            BlockPos m = ModernCannonScopeBind.mountOf(stack);
            tip.add(Component.literal(String.format("§a绑定 %d %d %d  镜头 侧%d 前%d",
                    m.getX(), m.getY(), m.getZ(),
                    ModernCannonScopeBind.camSide(stack), ModernCannonScopeBind.camFwd(stack))));
        } else {
            tip.add(Component.literal("§8未绑定炮座"));
        }
        tip.add(Component.literal(String.format("§8通常 ×%.1f · 上限 ×%.1f", d.defaultMag(), d.maxMag())));
    }
}

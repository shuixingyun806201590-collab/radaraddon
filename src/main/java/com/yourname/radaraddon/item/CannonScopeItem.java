package com.yourname.radaraddon.item;

import com.yourname.radaraddon.cannon.CannonScopeAttachments;
import com.yourname.radaraddon.cannon.CannonScopeSettings;
import com.yourname.radaraddon.network.SafeClientDispatch;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 光学炮镜：对准炮座右键安装；右键打开倍率/准星 GUI。
 */
public class CannonScopeItem extends BlockItem {

    public CannonScopeItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos();
        Player player = ctx.getPlayer();
        BlockEntity be = level.getBlockEntity(pos);

        if (!com.yourname.radaraddon.cannon.CannonScopeAim.isScopeMount(be)) {   // CREW-P3T card 3.3: also a turret trunnion
            return InteractionResult.PASS;
        }
        BlockPos mount = pos.immutable();
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(level instanceof ServerLevel sl) || player == null) return InteractionResult.FAIL;

        if (CannonScopeAttachments.has(sl, mount)) {
            player.displayClientMessage(Component.literal("§e该炮架已安装炮镜（潜行空手右键底座卸下）"), true);
            return InteractionResult.FAIL;
        }
        ItemStack held = ctx.getItemInHand();
        ItemStack one = held.split(1);
        byte side = CannonScopeAttachments.sideFromPlayer(sl, mount, player);
        if (!CannonScopeAttachments.install(sl, mount, one, side)) {
            if (!player.getInventory().add(one)) player.drop(one, false);
            return InteractionResult.FAIL;
        }
        String sideTxt = side < 0 ? "左侧" : "右侧";
        player.displayClientMessage(Component.literal("§a已安装光学炮镜（" + sideTxt + "）· 空手右键进镜 · 扳手切换左右"), true);
        return InteractionResult.CONSUME;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        // 不 startUsingItem：开 Screen 会立刻取消 use，导致闪关
        if (level.isClientSide) {
            SafeClientDispatch.run("com.yourname.radaraddon.client.ItemClientHooks",
                    "openCannonScopeConfig", InteractionHand.class, hand);
        }
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
        CannonScopeSettings.Data d = CannonScopeSettings.read(stack);
        tip.add(Component.literal("§7对准炮座右键安装（站哪侧挂哪侧）"));
        tip.add(Component.literal("§7右键：设置倍率 / 准星（松开右键保存）"));
        tip.add(Component.literal(String.format("§8通常 ×%.1f · 上限 ×%.1f · %s",
                d.defaultMag(), d.maxMag(), CannonScopeSettings.reticleLabel(d.reticle()))));
        tip.add(Component.literal("§7进镜：空手对准炮镜模型右键"));
    }
}

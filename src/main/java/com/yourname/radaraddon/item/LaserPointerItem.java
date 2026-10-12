package com.yourname.radaraddon.item;

import com.yourname.radaraddon.network.SafeClientDispatch;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 单兵激光指示器。RMB 开关照射；Shift+RMB 开 IFF/优先级。
 */
public class LaserPointerItem extends Item {

    public LaserPointerItem() {
        super(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isShiftKeyDown()) {
            if (level.isClientSide()) {
                SafeClientDispatch.run("com.yourname.radaraddon.client.ItemClientHooks",
                        "openLaserPointerConfig", InteractionHand.class, hand);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
        }
        if (!level.isClientSide()) {
            boolean on = LaserPointerOps.toggle(stack);
            level.playSound(null, player.blockPosition(),
                    on ? SoundEvents.STONE_BUTTON_CLICK_ON : SoundEvents.STONE_BUTTON_CLICK_OFF,
                    SoundSource.PLAYERS, 0.8f, on ? 1.2f : 0.8f);
            player.displayClientMessage(Component.literal(on
                    ? "§a激光指示器 开启"
                    : "§7激光指示器 关闭"), true);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.translatable("item.radaraddon.laserpointer.description_0"));
        int iff = LaserPointerOps.iff(stack);
        tip.add(Component.literal(LaserPointerOps.isOn(stack) ? "§cLASE ON" : "§8LASE OFF"));
        tip.add(Component.literal(iff == 0
                ? "§7IFF ----  PRI " + LaserPointerOps.priority(stack)
                : String.format("§7IFF %04d  PRI %d", iff, LaserPointerOps.priority(stack))));
        tip.add(Component.literal("§8右键开关 · Shift+右键 IFF/优先级"));
        tip.add(Component.literal("§8开启后按 G 标点到战术电台网（需同 IFF）"));
        tip.add(Component.literal("§8场外支援待命时左键在激光落点开火"));
    }
}

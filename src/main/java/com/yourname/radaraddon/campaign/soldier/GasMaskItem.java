package com.yourname.radaraddon.campaign.soldier;

import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.Multimap;
import com.yourname.radaraddon.item.BackpackRadioMaterial;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import java.util.List;
import java.util.function.Consumer;

/** Wearable utility gear. Only fallout consumes the optional filter, never ordinary hits. */
public final class GasMaskItem extends ArmorItem {
    public static final String TEXTURE = "radaraddon:textures/entity/gas_mask.png";
    private static final String USED = "FalloutPulses";

    public GasMaskItem() {
        // Reuse the radio's zero-armor, non-damageable material and its leather equip sound.
        super(BackpackRadioMaterial.INSTANCE, Type.HELMET, new Item.Properties().stacksTo(1));
    }

    private static int used(ItemStack stack) {
        return stack.hasTag() ? Math.max(0, stack.getTag().getInt(USED)) : 0;
    }

    public static boolean wornBy(LivingEntity wearer) {
        return wearer != null && wearer.getItemBySlot(EquipmentSlot.HEAD).getItem() instanceof GasMaskItem;
    }

    /** Called once per nonzero pulse, after overlapping circles have been combined. */
    public static boolean protect(ServerPlayer player) {
        if (!wornBy(player)) return false;
        int capacity = GasMaskConfig.capacity();
        if (capacity == 0) return true;
        ItemStack stack = player.getItemBySlot(EquipmentSlot.HEAD);
        int spent = used(stack);
        if (spent >= capacity - 1) {
            player.broadcastBreakEvent(EquipmentSlot.HEAD);
            stack.shrink(1);
        } else {
            stack.getOrCreateTag().putInt(USED, spent + 1);
        }
        return spent < capacity;
    }

    @Override
    public Multimap<Attribute, AttributeModifier> getDefaultAttributeModifiers(EquipmentSlot slot) {
        return ImmutableMultimap.of();
    }

    @Override
    public String getArmorTexture(ItemStack stack, Entity entity, EquipmentSlot slot, String type) {
        return TEXTURE;
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(new com.yourname.radaraddon.campaign.soldier.client.GasMaskModel());
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> lines, TooltipFlag flags) {
        lines.add(Component.translatable("item.radaraddon.gas_mask.hint").withStyle(ChatFormatting.GRAY));
        int capacity = GasMaskConfig.capacity();
        if (capacity > 0) {
            int left = Math.max(0, capacity - used(stack));
            lines.add(Component.translatable("item.radaraddon.gas_mask.remaining", left, capacity)
                    .withStyle(left * 5 <= capacity ? ChatFormatting.RED : ChatFormatting.DARK_GREEN));
        }
    }
}

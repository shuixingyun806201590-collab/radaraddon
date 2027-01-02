package com.yourname.radaraddon.cannon;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/** A portable supply of rounds, never a separate placed block. */
public final class CannonSupplyItem extends Item {
    public final CannonAmmo type;

    public CannonSupplyItem(CannonAmmo type) {
        super(new Properties().stacksTo(1));
        this.type = type;
    }

    public static ItemStack partial(CannonAmmo type, int rounds) {
        var item = switch (type) {
            case HEI -> AircraftCannonRegistry.HEI;
            case API -> AircraftCannonRegistry.API;
            case APDS -> AircraftCannonRegistry.APDS;
            case APHE -> AircraftCannonRegistry.APHE;
            case VT -> AircraftCannonRegistry.VT;
        };
        ItemStack stack = new ItemStack(item.get());
        if (rounds < AircraftCannonRules.CAPACITY) stack.getOrCreateTag().putInt("ammo", rounds);
        return stack;
    }

    public static int rounds(ItemStack stack) {
        var data = stack.getTag();
        return data != null && data.contains("ammo") ? AircraftCannonRules.remaining(data.getInt("ammo"))
                : AircraftCannonRules.CAPACITY;
    }

    @Override public void appendHoverText(ItemStack stack, Level level, List<Component> lines, TooltipFlag flag) {
        String key = type == CannonAmmo.VT ? "tooltip.radaraddon.cannon_vt_supply" : "tooltip.radaraddon.cannon_supply";
        lines.add(Component.translatable(key, rounds(stack), AircraftCannonRules.CAPACITY));
        lines.add(Component.translatable("tooltip.radaraddon.cannon_belt"));
    }

    @Override public boolean isBarVisible(ItemStack stack) { return rounds(stack) < AircraftCannonRules.CAPACITY; }
    @Override public int getBarWidth(ItemStack stack) { return Math.round(13f * rounds(stack) / AircraftCannonRules.CAPACITY); }
    @Override public int getBarColor(ItemStack stack) { return 0xe2b768; }
}

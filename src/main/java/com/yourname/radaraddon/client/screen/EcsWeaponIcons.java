package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.ecs2.EcsShooterKind;
import com.yourname.radaraddon.ecs2.EcsShooterState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.HashMap;
import java.util.Map;

/**
 * ECS-UI: the inventory icon of a controlled weapon, so the panel reads without the label. The icon is the item of the block the
 * weapon actually is (client copy of the shooter key's block; ships' shipyard chunks are loaded while the console is open), else
 * a family default. Client only, read-only on the client level; cached per key for {@link #TTL_MS}. Top-level class.
 */
public final class EcsWeaponIcons {
    static final long TTL_MS = 2000;
    private static final Map<Long, Object[]> CACHE = new HashMap<>();

    private EcsWeaponIcons() {}

    /** Draws the 16x16 icon at (x, y); false when there is no icon (the caller draws the family chip instead). */
    public static boolean draw(GuiGraphics g, EcsShooterState s, int x, int y) {
        ItemStack st = stack(s);
        if (st.isEmpty()) return false;
        g.renderItem(st, x, y);
        return true;
    }

    static ItemStack stack(EcsShooterState s) {
        long now = System.currentTimeMillis();
        Object[] hit = CACHE.get(s.key());
        if (hit != null && now - (long) hit[0] < TTL_MS) return (ItemStack) hit[1];
        ItemStack st = ItemStack.EMPTY;
        var level = Minecraft.getInstance().level;
        if (level != null) {
            Item it = level.getBlockState(BlockPos.of(s.key())).getBlock().asItem();
            if (it != null && it != Items.AIR) st = new ItemStack(it);
        }
        if (st.isEmpty()) st = fallback(s.kind());
        if (CACHE.size() > 256) CACHE.clear();
        CACHE.put(s.key(), new Object[]{now, st});
        return st;
    }

    private static ItemStack fallback(EcsShooterKind k) {
        String id = switch (k) {
            case CIWS -> "ciws";
            case RCWS -> "rcws_station";
            case VLS -> "portableantimissilemissile";
            case FLEET_SAM -> "";
        };
        if (id.isEmpty()) return ItemStack.EMPTY;
        Item it = ForgeRegistries.ITEMS.getValue(new ResourceLocation("radaraddon", id));
        return it == null || it == Items.AIR ? ItemStack.EMPTY : new ItemStack(it);
    }
}

package com.yourname.radaraddon.client;

import com.yourname.radaraddon.client.screen.ReconPhotoScreen;
import com.yourname.radaraddon.company.strike.StrikeOps;
import com.yourname.radaraddon.company.strike.StrikeTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.UUID;

/** 客户端入口：从物品 NBT 打开侦察照片界面。 */
public final class ReconPhotoClient {

    private ReconPhotoClient() {}

    public static void open(ItemStack stack) {
        if (stack == null || stack.getTag() == null) return;
        CompoundTag tag = stack.getTag().getCompound(StrikeOps.ITEM_TAG);
        StrikeTarget t = tag.contains("t") ? StrikeTarget.load(tag.getCompound("t")) : null;
        if (t == null) return;
        UUID key = tag.hasUUID("cid") ? tag.getUUID("cid") : new UUID(t.seed, t.slot);
        Minecraft mc = Minecraft.getInstance();
        mc.setScreen(new ReconPhotoScreen(mc.screen, key, t, tag.getByteArray("photo"), tag.getString("film"),
                tag.getString("date"), List.of()));
    }
}

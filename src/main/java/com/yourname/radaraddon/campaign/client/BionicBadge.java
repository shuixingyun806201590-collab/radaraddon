package com.yourname.radaraddon.campaign.client;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

/** Same transparent emblem on the operation atlas, corps card and relevant dispatches. */
public final class BionicBadge {
    private BionicBadge() {}
    public static final ResourceLocation ICON=new ResourceLocation("radaraddon","textures/gui/bionic.png");

    public static boolean article(CompoundTag page) {
        if (mentions(page.getString("headline")) || mentions(page.getString("body"))) return true;
        var wires=page.getList("bulletins",Tag.TAG_STRING);
        for (int i=0;i<wires.size();i++) if (mentions(wires.getString(i))) return true;
        return false;
    }
    private static boolean mentions(String text) {
        return text.contains("S50") || text.contains("猎杀蛛") || text.contains("仿生")
                || text.contains("牧蜘者") || text.contains("灰雾行者");
    }
}

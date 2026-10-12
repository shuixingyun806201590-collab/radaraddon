package com.yourname.radaraddon.client;

import com.yourname.radaraddon.client.screen.GroundEwScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/** 地面干扰站开屏。必须独立顶层类，禁止挂在 Block 内部。 */
@OnlyIn(Dist.CLIENT)
public final class GroundEwClientHooks {
    private GroundEwClientHooks() {}

    public static void open(BlockPos pos) {
        Minecraft.getInstance().setScreen(new GroundEwScreen(pos));
    }
}

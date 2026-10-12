package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.common.Mod;

/**
 * 红外挂架调参已改空手右键立刻开 GUI（{@code RackTuneEvents}），不再长按。
 * 保留类名与常量，避免并行会话找不到符号。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class IrRackHoldClient {

    public static final int LONG_PRESS_TICKS = 12;

    private IrRackHoldClient() {}
}

package com.yourname.radaraddon.client;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * /sonicboom [mps] 本机音爆触发速度。顶层类，禁止内部 record。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class SonicBoomCommands {

	private SonicBoomCommands() {}

	@SubscribeEvent
	public static void onRegister(RegisterClientCommandsEvent event) {
		event.getDispatcher().register(
				Commands.literal("sonicboom")
						.executes(ctx -> {
							ctx.getSource().sendSuccess(SonicBoomCommands::status, false);
							return 1;
						})
						.then(Commands.literal("reset").executes(ctx -> {
							SonicBoomClient.setSoundMps(SonicBoomClient.DEFAULT_SOUND_MPS);
							ctx.getSource().sendSuccess(SonicBoomCommands::status, false);
							return 1;
						}))
						.then(Commands.literal("debug").executes(ctx -> {
							SonicBoomClient.toggleDebug();
							ctx.getSource().sendSuccess(SonicBoomCommands::status, false);
							return 1;
						}))
						.then(Commands.argument("mps", DoubleArgumentType.doubleArg(1.0, 2000.0)).executes(ctx -> {
							double mps = DoubleArgumentType.getDouble(ctx, "mps");
							SonicBoomClient.setSoundMps(mps);
							ctx.getSource().sendSuccess(SonicBoomCommands::status, false);
							return 1;
						}))
		);
	}

	private static Component status() {
		return Component.literal(String.format(
				"声速 %.1f m/s：超过它的飞行器/弹，激波锥扫过你时响一次（双响）；0.93–1.05 马赫挂蒸汽锥。诊断 %s（/sonicboom debug）",
				SonicBoomClient.soundMps(), SonicBoomClient.debug ? "开" : "关"));
	}
}

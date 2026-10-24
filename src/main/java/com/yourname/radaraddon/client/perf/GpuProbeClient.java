package com.yourname.radaraddon.client.perf;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * /gpuprobe start [秒] | ab &lt;launchers|missiles|trails|contest|icons|all&gt; [秒] | stop: GPU timings of this mod's render work
 * (GpuProbe). The report goes to chat and latest.log.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class GpuProbeClient {
	private GpuProbeClient() {}

	@SubscribeEvent
	public static void onRegister(RegisterClientCommandsEvent event) {
		event.getDispatcher().register(Commands.literal("gpuprobe")
				.executes(GpuProbeClient::help)
				.then(Commands.literal("start")
						.executes(c -> start(c, 10, 0))
						.then(Commands.argument("seconds", IntegerArgumentType.integer(2, 300))
								.executes(c -> start(c, IntegerArgumentType.getInteger(c, "seconds"), 0))))
				.then(Commands.literal("ab")
						.then(Commands.argument("feature", StringArgumentType.word())
								.suggests((c, b) -> {
									for (String f : GpuProbe.FEATURE) b.suggest(f);
									return b.suggest("all").buildFuture();
								})
								.executes(c -> ab(c, 30))
								.then(Commands.argument("seconds", IntegerArgumentType.integer(4, 600))
										.executes(c -> ab(c, IntegerArgumentType.getInteger(c, "seconds"))))))
				.then(Commands.literal("stop").executes(GpuProbeClient::stop)));
	}

	private static int help(CommandContext<CommandSourceStack> c) {
		say(c, "§e/gpuprobe start [秒=10]§7 计时本模组各渲染段的 GPU 耗时；§e/gpuprobe ab <功能|all> [秒=30]§7 每 "
				+ GpuProbe.BLOCK + " 帧轮流关掉一项比较整帧 GPU 时间（功能：launchers missiles trails contest icons）；§e/gpuprobe stop§7 提前出报告");
		return 1;
	}

	private static int start(CommandContext<CommandSourceStack> c, int seconds, int mask) {
		if (GpuProbe.on()) GpuProbe.stop();
		if (!GpuProbe.start(seconds, mask)) {
			say(c, "§c显卡驱动不支持 GL 时间戳查询（需要 OpenGL 3.3 或 ARB_timer_query）");
			return 0;
		}
		say(c, "§a开始 GPU 计时 " + seconds + " 秒" + (mask != 0 ? "（A/B：画面会每半秒闪掉一项，属正常）" : "") + "，结束后报告写到聊天栏和 latest.log");
		return 1;
	}

	private static int ab(CommandContext<CommandSourceStack> c, int seconds) {
		String name = StringArgumentType.getString(c, "feature");
		int mask;
		if (name.equals("all")) mask = (1 << GpuProbe.FEATURE.length) - 1;
		else {
			int f = GpuProbe.feature(name);
			if (f < 0) {
				say(c, "§c未知功能 " + name + "（launchers missiles trails contest icons all）");
				return 0;
			}
			mask = 1 << f;
		}
		return start(c, seconds, mask);
	}

	private static int stop(CommandContext<CommandSourceStack> c) {
		if (!GpuProbe.on()) {
			say(c, "§7GPU 计时未开启");
			return 0;
		}
		GpuProbe.stop();
		return 1;
	}

	private static void say(CommandContext<CommandSourceStack> c, String text) {
		c.getSource().sendSystemMessage(Component.literal(text));
	}
}

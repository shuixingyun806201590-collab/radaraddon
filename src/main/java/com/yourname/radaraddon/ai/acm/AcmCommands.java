package com.yourname.radaraddon.ai.acm;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.acm.train.AcmTrainer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * OP {@code /radar_acm on|off|status|aggression <0..1>|tier rookie|veteran|ace|mixed|reload}: switches FighterAirPilot's
 * air-to-air between the old paths (off, default) and the ACM brain; tier picks the pilot persona difficulty
 * (default mixed); {@code tier reload} re-reads tiers.json (world &gt; jar, {@link AcmTierFiles}). Stored in
 * {@link AcmSavedData}.
 * <p>Training ({@link AcmTrainer}): {@code train start <blue> <red> 1v1|2v2|3v3|mix [rounds] [population] [seed]}
 * (until stop; start always mixes 1v1/2v2/3v3 per round), old {@code train <blue> <red> 1v1|2v2|3v3|mix <gens> <rounds> [population] [seed]} (0 gens = until stop),
 * {@code train status|stop}, {@code train resume <run-id>}, {@code train export <name> [run-id]}.
 * Top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AcmCommands {

	private AcmCommands() {
	}

	@SubscribeEvent
	public static void onRegister(RegisterCommandsEvent event) {
		event.getDispatcher().register(Commands.literal("radar_acm")
				.requires(s -> s.hasPermission(2))
				.executes(c -> status(c.getSource()))
				.then(Commands.literal("on").executes(c -> set(c.getSource(), true)))
				.then(Commands.literal("off").executes(c -> set(c.getSource(), false)))
				.then(Commands.literal("status").executes(c -> status(c.getSource())))
				.then(Commands.literal("aggression")
						.then(Commands.argument("value", DoubleArgumentType.doubleArg(0.0, 1.0))
								.executes(c -> aggression(c.getSource(), DoubleArgumentType.getDouble(c, "value")))))
				.then(Commands.literal("tier")
						.then(Commands.literal("rookie").executes(c -> tier(c.getSource(), AcmTier.ROOKIE)))
						.then(Commands.literal("veteran").executes(c -> tier(c.getSource(), AcmTier.VETERAN)))
						.then(Commands.literal("ace").executes(c -> tier(c.getSource(), AcmTier.ACE)))
						.then(Commands.literal("mixed").executes(c -> tier(c.getSource(), AcmTier.MIXED)))
						.then(Commands.literal("reload").executes(c -> tierReload(c.getSource()))))
				.then(Commands.literal("train")
						.then(Commands.literal("status").executes(c -> reply(c.getSource(), AcmTrainer.status(c.getSource().getServer()), false)))
						.then(Commands.literal("stop").executes(c -> reply(c.getSource(), AcmTrainer.stop(), true)))
						.then(Commands.literal("start")
								.then(Commands.argument("args", StringArgumentType.greedyString())
										.executes(c -> train(c.getSource(),
												"start " + StringArgumentType.getString(c, "args")))))
						.then(Commands.literal("resume")
								.then(Commands.argument("runId", StringArgumentType.word())
										.executes(c -> reply(c.getSource(), AcmTrainer.resume(c.getSource().getServer(),
												c.getSource().getPlayer(), StringArgumentType.getString(c, "runId")), true))))
						.then(Commands.literal("export")
								.then(Commands.argument("name", StringArgumentType.word())
										.executes(c -> reply(c.getSource(), AcmTrainer.export(c.getSource().getServer(),
												StringArgumentType.getString(c, "name"), null), true))
										.then(Commands.argument("runId", StringArgumentType.word())
												.executes(c -> reply(c.getSource(), AcmTrainer.export(c.getSource().getServer(),
														StringArgumentType.getString(c, "name"),
														StringArgumentType.getString(c, "runId")), true)))))
						// train <blueUnit> <redUnit> 1v1|2v2 <generations> <roundsPerCandidate> [population] [seed]
						.then(Commands.argument("args", StringArgumentType.greedyString())
								.executes(c -> train(c.getSource(), StringArgumentType.getString(c, "args"))))));
	}

	private static int set(CommandSourceStack src, boolean on) {
		AcmSavedData.get(src.getServer()).setEnabled(on);
		AcmToggle.refresh(src.getServer());
		src.sendSuccess(() -> Component.literal("ACM 空战大脑：" + (on ? "开" : "关")
				+ (on ? "（空空交战改走公平感知 + 包线开火；对地/直升机/轰炸不变）" : "（恢复旧空战逻辑）")), true);
		return 1;
	}

	private static int aggression(CommandSourceStack src, double value) {
		AcmSavedData.get(src.getServer()).setAggression(value);
		AcmToggle.refresh(src.getServer());
		return status(src);
	}

	private static int tier(CommandSourceStack src, int tier) {
		AcmSavedData.get(src.getServer()).setTier(tier);
		AcmToggle.refresh(src.getServer());
		return status(src);
	}

	private static int tierReload(CommandSourceStack src) {
		String msg = AcmTierFiles.reload(src.getServer());
		src.sendSuccess(() -> Component.literal("ACM 难度档文件：" + msg), true);
		return 1;
	}

	private static int train(CommandSourceStack src, String args) {
		try {
			return reply(src, AcmTrainer.start(src.getServer(), src.getPlayer(), args), true);
		} catch (RuntimeException e) {
			src.sendFailure(Component.literal(e.getMessage() == null ? e.toString() : e.getMessage()));
			return 0;
		}
	}

	private static int reply(CommandSourceStack src, String msg, boolean broadcast) {
		src.sendSuccess(() -> Component.literal(msg), broadcast);
		return 1;
	}

	private static int status(CommandSourceStack src) {
		AcmSavedData data = AcmSavedData.get(src.getServer());
		AcmWez wez = AcmWez.shared();
		String msg = "ACM：" + (data.enabled() ? "开" : "关") + "，激进度 " + data.aggression()
				+ "，难度 " + AcmTier.name(data.tier())
				+ "，包线表 " + (wez.isFallback() ? "内置保守表(资源缺失)" : "wez.json")
				+ "，机动插件 " + (AcmManeuvers.get() == null ? "无" : "已挂")
				+ "，难度档文件 " + (AcmTierBook.current() == null ? "无(按船号生成性格)" : AcmTierBook.current().describe())
				+ (AcmTrainer.running() ? "，训练进行中(/radar_acm train status)" : "");
		src.sendSuccess(() -> Component.literal(msg), false);
		return 1;
	}
}

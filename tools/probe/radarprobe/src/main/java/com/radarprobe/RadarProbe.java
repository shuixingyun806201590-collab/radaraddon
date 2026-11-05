package com.radarprobe;

import com.mojang.logging.LogUtils;
import java.nio.file.Path;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;

/**
 * PR-1 Radar Probe: a server-only diagnostics mod. Writes {@code <server>/radar/probe-<start time>.jsonl}: every tracked
 * round's spawn, impacts (cancelled or not, by whom), explosion starts (cancelled or not), detonations (blocks /
 * entities), hurt / final damage near its bursts, TAOV HP before / after, and its removal with a one-word verdict;
 * plus Early Warning's own diagnostic lines in the same order. Records only: changes nothing in the game.
 */
@Mod(RadarProbe.MOD_ID)
public final class RadarProbe {
	public static final String MOD_ID = "radarprobe";
	public static final Logger LOGGER = LogUtils.getLogger();

	public RadarProbe() {
		MinecraftForge.EVENT_BUS.register(ProbeEvents.class);
		MinecraftForge.EVENT_BUS.addListener(RadarProbe::starting);
		MinecraftForge.EVENT_BUS.addListener(RadarProbe::stopping);
		MinecraftForge.EVENT_BUS.addListener(RadarProbe::commands);
	}

	private static void starting(ServerStartingEvent event) {
		Path dir = FMLPaths.GAMEDIR.get().resolve("radar");
		ProbeConfig.load(dir);
		ProbeEvents.reset();
		if (!ProbeConfig.enabled) {
			LOGGER.info("[radarprobe] disabled in {}", dir.resolve("probe.properties"));
			return;
		}
		ProbeWriter.start(dir);
		if (ProbeConfig.tapLog) ProbeLogTap.install();
		ProbeWriter.emit(Json.of("session").s("probe", "1.1.7").s("earlyWarning", ProbeReflect.radaraddonVersion())
				.s("vs", ModList.get().isLoaded("valkyrienskies") ? "yes" : "no").s("taov", ProbeReflect.taovLoaded() ? "yes" : "no")
				.s("cbc", ModList.get().isLoaded("createbigcannons") ? "yes" : "no").s("config", ProbeConfig.describe())
				.n("wallMs", System.currentTimeMillis()));
		LOGGER.info("[radarprobe] recording to {} ({})", dir, ProbeConfig.describe());
	}

	private static void stopping(ServerStoppingEvent event) {
		ProbeEvents.endAll("server_stopping");
		ProbeCampaign.flush();
		ProbeWriter.emit(Json.of("session_end").n("wallMs", System.currentTimeMillis()).s("hotfix", ProbeHotfix.status() + " " + ProbeHotfixIr.status()));
		ProbeLogTap.uninstall();
		ProbeWriter.stop();
	}

	private static void commands(RegisterCommandsEvent event) {
		ProbeCommands.register(event.getDispatcher());
	}
}

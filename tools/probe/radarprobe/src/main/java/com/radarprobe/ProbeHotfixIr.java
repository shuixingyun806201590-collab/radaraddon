package com.radarprobe;

import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelAccessor;
import net.minecraftforge.fml.ModList;

/**
 * HF-2: runtime patch for SL-1 on an Early Warning build without it (fix/sam-lost-guidance not deployed). Ship IR SAMs
 * (antiairmissiletanshe) whose seeker never locked, or lost its lock past the seeker memory, flew on thrust to the
 * 1500-block envelope (probe 11-03: 9 rounds, up to y=652). At the head of AntiairmissiletrailProcedure.execute this
 * reads the seeker outcome Early Warning saved last tick (radaraddon_irs_out: 1 TRACK, 2 MEMORY = guided) and counts
 * unguided ticks; 20 after a lost lock / 40 never locked -> Early Warning's own explode procedure, original skipped.
 * Not counted: before the seeker's first step, dud / free fall, dual-mode rounds (their radar midcourse is not saved).
 * Turns itself off when the main jar already has SL-1 (IrSeekerFlight.NBT_BLIND). Server thread only; switch: hotfixIrSamBlind.
 */
public final class ProbeHotfixIr {
	public static volatile boolean on = true;
	public static final String BLIND = "radarprobe_irs_blind", HAD = "radarprobe_irs_had";
	public static final int LOST_TICKS = 20, SEARCH_TICKS = 40;
	static final AtomicLong CAUGHT = new AtomicLong();
	private static volatile boolean resolved;
	private static volatile Method explode, inFreefall, isDud;

	private ProbeHotfixIr() {}

	/** @return true when the round was self-destructed here (the mixin then skips the original tick). */
	public static boolean blindHead(LevelAccessor world, double x, double y, double z, Entity m) {
		if (!on || world == null || m == null || world.isClientSide() || !m.isAlive()) return false;
		CompoundTag t = m.getPersistentData();
		if (!t.getBoolean("radaraddon_irs_owned") || !t.contains("radaraddon_irs_at")) return false; // seeker not stepped yet
		if ("AA_IR_RADAR".equals(t.getString("radaraddon_aam_kind"))) return false;
		if (!resolve()) return false;
		try {
			if (Boolean.TRUE.equals(inFreefall.invoke(null, m)) || Boolean.TRUE.equals(isDud.invoke(null, m))) return false;
		} catch (Throwable ex) {
			return false;
		}
		int out = t.getInt("radaraddon_irs_out");
		if (out == 1 || out == 2) {
			t.remove(BLIND);
			if (out == 1) t.putBoolean(HAD, true);
			return false;
		}
		int blind = t.getInt(BLIND) + 1;
		t.putInt(BLIND, blind);
		boolean had = t.getBoolean(HAD);
		if (blind < (had ? LOST_TICKS : SEARCH_TICKS)) return false;
		try {
			ProbeWriter.emit(Json.of("hotfix_ir_blind").n("n", CAUGHT.incrementAndGet()).n("id", m.getId()).n("age", m.tickCount)
					.n("blindTicks", blind).bool("hadLock", had).xyz("pos", x, y, z).n("launchShip", t.getLong("launch_ship")));
			explode.invoke(null, world, x, y, z, m);
			return true;
		} catch (Throwable ex) {
			RadarProbe.LOGGER.warn("[radarprobe] HF-2 self-destruct failed, original tick runs: {}", ex.toString());
			return false;
		}
	}

	private static synchronized boolean resolve() {
		if (resolved) return explode != null;
		resolved = true;
		try {
			ClassLoader cl = ModList.get().getModContainerById("radaraddon").map(c -> c.getMod().getClass().getClassLoader()).orElse(null);
			if (cl == null) return false;
			try {
				Class.forName("com.yourname.radaraddon.guidance.ir.IrSeekerFlight", false, cl).getField("NBT_BLIND");
				RadarProbe.LOGGER.info("[radarprobe] HF-2 off: Early Warning already has SL-1");
				return false;
			} catch (NoSuchFieldException notYet) {
				// main jar without SL-1: patch
			}
			Class<?> drop = Class.forName("com.yourname.radaraddon.AamDropSafe", true, cl);
			inFreefall = drop.getMethod("inFreefall", Entity.class);
			isDud = drop.getMethod("isDud", Entity.class);
			explode = Class.forName("com.yourname.radaraddon.bread.procedures.PortableantiairmissileexplodeProcedure", true, cl)
					.getMethod("execute", LevelAccessor.class, double.class, double.class, double.class, Entity.class);
			return true;
		} catch (Throwable ex) {
			explode = null;
			RadarProbe.LOGGER.warn("[radarprobe] HF-2 off: Early Warning classes not found ({})", ex.toString());
			return false;
		}
	}

	static String status() {
		return "hotfixIrSamBlind=" + on + " caught=" + CAUGHT.get();
	}
}

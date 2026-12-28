package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.client.perf.FlightTraceContext;

import java.lang.management.ManagementFactory;
import java.util.Locale;
import com.yourname.radaraddon.debug.CombatPerfProbe;
import com.yourname.radaraddon.debug.AirCombatProbe;
import com.yourname.radaraddon.debug.AirCombatReport;
import net.minecraft.client.Minecraft;
import net.minecraftforge.client.event.RenderLevelStageEvent;

/**
 * FM2-0 (docs/ai/plans/2026-11-25-farmesh2-hybrid-terrain-streaming.md §2): every frame's raw time and what happened in it, on
 * one monotonic clock (System.nanoTime), while the self-check runs: the whole frame (AFTER_SKY to AFTER_SKY); the render
 * stages' times within it (sky to solid blocks: vanilla's solid layer and Distant Horizons', which it draws at that layer's
 * head; solid to translucent; translucent to the level's end); this mod's parts (DhGroundFrameClock: tick, tiles come, render
 * stage, rings, asks, cover, colours, upload, swap); collections and their ms in the frame; the integrated server's last tick;
 * whether the mesh was on. CPU times on the render thread as the stages were reached, not the GPU's. Stored in fixed pages allocated
 * on first use; report(): the distribution, lows, spikes and the slowest 20 frames with what was in them;
 * csv(): every frame. Render thread. Top-level (project rule).
 */
final class DhGroundFrameTrace {
	private DhGroundFrameTrace() {
	}

	static final int CAP = 1 << 16;
	/** Stage stamps kept: sky (start), solid, translucent, level end. */
	private static final int S_SOLID = 0, S_TRANS = 1, S_LEVEL = 2, STAGES = 3;
	private static final int C_START = 0, C_WHOLE = 1, C_STAGE = 2, C_PART = C_STAGE + STAGES, C_GC_N = C_PART + DhGroundFrameClock.ALL, C_GC_MS = C_GC_N + 1,
		C_SERVER = C_GC_MS + 1, C_MESH = C_SERVER + 1, C_LANDING=C_MESH+1, C_TAIL=C_LANDING+8, C_FLIGHT=C_TAIL+DhGroundFrameTail.WIDTH, C_HEAP=C_FLIGHT+DhGroundMesh.FLIGHT_TRACE_WIDTH, C_COMBAT=C_HEAP+1, C_LIGHT=C_COMBAT+com.yourname.radaraddon.debug.CombatPerfProbe.WIDTH, C_GPU=C_LIGHT+com.yourname.radaraddon.dhground.client.cloud.CumulusRenderer.LIGHT_TRACE_WIDTH, C_EXTRA=C_GPU+3, C_CONTEXT=C_EXTRA+5,
        C_VERIFY=C_CONTEXT+1, C_PRESENT=C_VERIFY+1, C_GENERATED=C_PRESENT+1,
        C_DETAIL=C_GENERATED+1, C_GC_SPLIT=C_DETAIL+CombatPerfProbe.DETAIL_WIDTH, C_AIR=C_GC_SPLIT+FlightTraceGc.WIDTH, C_QUEUE=C_AIR+AirCombatProbe.WORDS, C_GROUND=C_QUEUE+4, W=C_GROUND+DhGroundFrameClock.GROUND_PHASES.length;
    private static final long[] extra=new long[3];
    private static long allocStart;
    private static final long[] discarded=new long[com.yourname.radaraddon.debug.CombatPerfProbe.WIDTH];
	private static final int PAGE = 256;
	private static final long[][] pages = new long[CAP / PAGE][];
	private static long[] writablePage(int slot) {
		int i = slot / PAGE;
		if (pages[i] == null) pages[i] = new long[PAGE * W];
		return pages[i];
	}
	static void release() {
		java.util.Arrays.fill(pages, null);
		n = 0;
	}
	private static int n;
	private static boolean on, manual;
	private static DhGroundStallSampler sampler;
	static boolean manual() { return manual; }
	static String startManual() { return startManual(false); }
	static String startManual(boolean stacks) {
		if(on || DhGroundSelfCheck.running()) return "[DhGround] a frame trace is already running";
		if(Minecraft.getInstance().level==null) return "[DhGround] enter a world before tracing";
		start(); manual=true; FlightGpuTrace.start();
		DhGroundSeatedPlayerAudit.start(t0);
		if(stacks || !Boolean.getBoolean("radaraddon.disableTailStacks")) {
            sampler=new DhGroundStallSampler(Thread.currentThread(),t0,!stacks);
            sampler.start();
        }
		return "[DhGround] frame trace started"+(stacks?" with slow-frame stacks":sampler!=null?" with bounded slow-frame stack samples":"")+"; fly normally, then /radar_farmesh trace stop";
	}
	static String stopManual() {
		if(!manual) return "[DhGround] no manual trace running";
		try {
			try { FlightGpuTrace.stop(); }
			finally { manual=false; stop(); DhGroundSeatedPlayerAudit.stop(); }
			String name="farmesh-flight-"+System.currentTimeMillis();
			var dir=Minecraft.getInstance().gameDirectory.toPath();
			java.nio.file.Files.writeString(dir.resolve(name+".txt"),report()+DhGroundSeatedPlayerAudit.report()+(sampler==null?"":sampler.report()));
			writeCsv(dir.resolve(name+"-frames.csv"));
			return "[DhGround] saved "+name+".txt and "+name+"-frames.csv ("+frames()+" frames)";
		} catch(java.io.IOException e) { return "[DhGround] trace save failed: "+e.getClass().getSimpleName(); }
		finally { sampler=null; release(); }
	}
	// Explicitly armed comparison only. Standard /trace start and stop retain ownership.
	private static boolean checked;
	private static long comparisonStart;
	private static Thread exporting;
	static void endComparison() {
		if (comparisonStart!=0) comparisonTick(null);
		if (exporting!=null && exporting.isAlive()) {
			try { exporting.join(2000); }
			catch(InterruptedException interrupted){Thread.currentThread().interrupt();}
		}
	}
	static void comparisonTick(Minecraft mc) {
		if (comparisonStart!=0) {
			if (!manual || comparisonStart!=t0) { comparisonStart=0; return; }
			if (mc!=null && mc.level!=null && frames()<CAP && System.nanoTime()-comparisonStart<630_000_000_000L) return;
			comparisonStart=0;
			try {
				try { FlightGpuTrace.stop(); }
				finally { manual=false; stop(); DhGroundSeatedPlayerAudit.stop(); }
				var snapshot = new CsvSnapshot(pages.clone(),n);
				var path=Minecraft.getInstance().gameDirectory.toPath().resolve("farmesh-flight-"+System.currentTimeMillis()+"-frames.csv");
				Thread exporter=new Thread(()->{
					try {
						var tmp=path.resolveSibling(path.getFileName()+".tmp");
						try(var writer=java.nio.file.Files.newBufferedWriter(tmp)){snapshot.write(writer);}
						java.nio.file.Files.move(tmp,path,java.nio.file.StandardCopyOption.ATOMIC_MOVE);
						com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[Perf109] saved {} intervals at {}",snapshot.frames(),path);
					} catch(Exception e) { com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[Perf109] CSV export failed",e); }
				},"radaraddon-flight-export");
				exporter.setPriority(Thread.MIN_PRIORITY);
				exporting=exporter;
				exporter.start();
			} finally {sampler=null;release();}
			return;
		}
		if (checked || mc.level==null || mc.player==null || mc.player.tickCount<400) return;
		checked=true;
		if(on || DhGroundSelfCheck.running())return;
		try {
			var flag=mc.gameDirectory.toPath().resolve("perf109-flight.once");
			if (!java.nio.file.Files.isRegularFile(flag,java.nio.file.LinkOption.NOFOLLOW_LINKS)
					|| java.nio.file.Files.size(flag)>32 || !"1798380444888".equals(java.nio.file.Files.readString(flag).strip()))return;
			java.nio.file.Files.delete(flag);
			String result=startManual(false);
			if(manual)comparisonStart=t0;
			com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[Perf109] one-shot 630 s comparison {}",result);
		} catch(java.io.IOException e) { com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[Perf109] cannot consume marker",e); }
	}

	private static long t0, frameStart;
	private static final long[] STAMP = new long[STAGES];
	private static FlightTraceGc gc;

	static void start() {
		release();
		frameStart = 0;
		gc = new FlightTraceGc(ManagementFactory.getGarbageCollectorMXBeans());
		t0 = System.nanoTime();
		java.util.Arrays.fill(STAMP, -1);
		on = true;
		com.yourname.radaraddon.debug.CombatPerfProbe.enable(true);
        AirCombatProbe.enable(true);
		FlightTraceContext.reset();
		DhGroundFrameTail.start();
	}

	static void stop() {
		on = false;
		com.yourname.radaraddon.debug.CombatPerfProbe.enable(false);
        AirCombatProbe.enable(false);
		if(sampler!=null) sampler.stop();
		DhGroundFrameTail.stop();
	}

	static int frames() {
		return Math.min(n, CAP);
	}

	/** A render stage reached (before this mod's own work in it). */
	static void stage(RenderLevelStageEvent.Stage st) {
		if (!on || frameStart == 0) return;
		int s = st == RenderLevelStageEvent.Stage.AFTER_SOLID_BLOCKS ? S_SOLID : st == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS ? S_TRANS : st == RenderLevelStageEvent.Stage.AFTER_LEVEL ? S_LEVEL : -1;
		int k=st==RenderLevelStageEvent.Stage.AFTER_ENTITIES?0:st==RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES?1:st==RenderLevelStageEvent.Stage.AFTER_PARTICLES?2:-1;
        if(k>=0 && extra[k]<0)extra[k]=System.nanoTime()-frameStart;
        if (s >= 0 && STAMP[s] < 0) STAMP[s] = System.nanoTime() - frameStart;
	}

	/** AFTER_SKY: the frame before is over (its parts in partNow, before DhGroundFrameClock clears them); t is now. */
	static void frame(long t, long[] partNow, boolean paused) {
		if (!on) return;
		long allocated=DhGroundFrameClock.threadAllocated();
        if (frameStart != 0 && (!paused || manual)) {
			int slot = n % CAP;
			long[] rows = writablePage(slot);
			int o = (slot % PAGE) * W;
			java.util.Arrays.fill(rows,o+C_GPU,o+C_EXTRA,-1L);
            FlightGpuTrace.boundary(rows,o+C_GPU);
            System.arraycopy(extra,0,rows,o+C_EXTRA,3);
            rows[o+C_EXTRA+3]=allocated>=allocStart && allocStart>=0?allocated-allocStart:-1;
            rows[o+C_EXTRA+4]=paused?1:0;
            if (DhGroundFlightRadius.suspended()) CombatPerfProbe.count(CombatPerfProbe.GEAR_TERRAIN_OFF);
            com.yourname.radaraddon.debug.CombatPerfProbe.drain(rows,o+C_COMBAT);
            CombatPerfProbe.drainDetails(rows,o+C_DETAIL);
            AirCombatProbe.drain(rows,o+C_AIR);
            DhGroundFrameTail.presented(rows,o+C_PRESENT);
			com.yourname.radaraddon.dhground.client.cloud.CumulusRenderer.traceLighting(rows,o+C_LIGHT);
			rows[o + C_START] = frameStart - t0;
			rows[o + C_WHOLE] = t - frameStart;
			for (int s = 0; s < STAGES; s++) rows[o + C_STAGE + s] = STAMP[s];
			System.arraycopy(partNow, 0, rows, o + C_PART, DhGroundFrameClock.ALL);
			gc.sample(rows, o + C_GC_N, o + C_GC_SPLIT);
			rows[o + C_SERVER] = serverTick();
			rows[o + C_MESH] = DhGroundConfig_mesh() ? 1 : 0;
			DhGroundMesh.landingTrace(rows,o+C_LANDING);
			DhGroundMesh.flightTrace(rows,o+C_FLIGHT);
			DhGroundMesh.queueTrace(rows, o+C_QUEUE);
			System.arraycopy(DhGroundFrameClock.GROUND_PHASES,0,rows,o+C_GROUND,DhGroundFrameClock.GROUND_PHASES.length);
			rows[o+C_VERIFY] = DhGroundFrameTail.copy(rows,o+C_TAIL,t);
			rows[o+C_CONTEXT] = FlightTraceContext.interval(frameStart, paused, rows[o+C_VERIFY]!=0);
			// Heap in use (MiB) at this frame end: with ZGC near its maximum, collections run back to back and threads stall on allocation.
			Runtime rt = Runtime.getRuntime();
			rows[o + C_HEAP] = (rt.totalMemory() - rt.freeMemory()) >> 20;
			n++;
		} else {
            FlightTraceContext.interval(frameStart, paused, 0, 0);
            FlightGpuTrace.boundary(null,-1);
            com.yourname.radaraddon.debug.CombatPerfProbe.drain(discarded,0);
            CombatPerfProbe.drainDetails(null,0);
            AirCombatProbe.drain(null,0);
            DhGroundFrameTail.presented(null,0);
            gc.sample(null, 0, 0);
		}
		allocStart=allocated;
        java.util.Arrays.fill(extra,-1L);
        frameStart = t;
		DhGroundFrameTail.boundary(t);
		if(sampler!=null) sampler.boundary(t, n == 0 ? 0 : at(frames() - 1, C_CONTEXT));
		java.util.Arrays.fill(STAMP, -1);
	}

	private static boolean DhGroundConfig_mesh() {
		try {
			return DhGroundMesh.on();
		} catch (RuntimeException notLoaded) {
			return false;
		}
	}

	/** The integrated server's last tick (ns), -1 on a server. */
	private static long serverTick() {
		Minecraft mc = Minecraft.getInstance();
		var s = mc == null ? null : mc.getSingleplayerServer();
		if (s == null) return -1;
		try {
			int i = s.getTickCount() - 1;
			return i < 0 ? -1 : s.tickTimes[i % s.tickTimes.length];
		} catch (RuntimeException racing) {
			return -1;
		}
	}

	private static long at(int i, int c) {
		int slot = (n - frames() + i) % CAP;
		return pages[slot / PAGE][(slot % PAGE) * W + c];
	}

	/** The distribution and the slowest frames, as text for the self-check's file. */
	static String report() {
		int m = frames();
		StringBuilder b = new StringBuilder("\n== FM2-0 frame times (AFTER_SKY sampling intervals; monotonic clock, not GPU) ==\n");
		if (m == 0) return b.append("no frames\n").toString();
		FlightTraceContext.Summary context = new FlightTraceContext.Summary(m);
        long pac=0,fx=0,burst=0,gap=0,serverMax=0,verifiedNs=0,present=0,generated=0,observedNs=0;
        long[] detail = new long[CombatPerfProbe.DETAIL_WIDTH];
        int verified=0,bypass=0;
        AirCombatReport air = new AirCombatReport(m);
		for(int i=0;i<m;i++) {
			context.add(at(i,C_WHOLE), (int)at(i,C_CONTEXT));
            int slot = (n - m + i) % CAP;
            air.frame(at(i,C_START), at(i,C_WHOLE), at(i,C_CONTEXT), pages[slot/PAGE], (slot%PAGE)*W+C_AIR);
			pac+=at(i,C_COMBAT+com.yourname.radaraddon.debug.CombatPerfProbe.PAC_EVENTS);
			fx+=at(i,C_COMBAT+CombatPerfProbe.CLIENT_FX_CALLS);
            burst+=at(i,C_COMBAT+CombatPerfProbe.SERVER_BURST_CALLS);
            serverMax=Math.max(serverMax,at(i,C_COMBAT+CombatPerfProbe.SERVER_TICK_MAX_NS));
            gap=Math.max(gap,detail(i,CombatPerfProbe.SERVER_GAP_NS));
            for(int j=1;j<detail.length;j++) detail[j]+=at(i,C_DETAIL+j);
            if(at(i,C_VERIFY)!=0 && at(i,C_WHOLE)>0) {
                verified++;
                verifiedNs+=at(i,C_WHOLE);
                if(at(i,C_VERIFY)==2) bypass++;
            }
            if(at(i,C_PRESENT)>=0 && at(i,C_GENERATED)>=0) {
                observedNs+=at(i,C_WHOLE);
                present+=at(i,C_PRESENT);
                generated+=at(i,C_GENERATED);
            }
		}
		b.append(context.report());
        if(verifiedNs>0) b.append(String.format(Locale.ROOT,
                "Verified scene renders including stalls: n=%d flip_bypass=%d rate=%.2f Hz. render_evidence=1 single flip, 2 Forge end/start with no flip, 0 ambiguous.%n",
                verified,bypass,verified*1e9/verifiedNs));
        if(observedNs>0 && present>0) b.append(String.format(Locale.ROOT,
                "Optional FramePulse: successful presents=%d (%.2f Hz), generated=%d over %.2f s. Async deltas can straddle intervals. Do not add to scene renders.%n",
                present,present*1e9/observedNs,generated,observedNs/1e9));
        else b.append("No successful FramePulse presents observed. Display rate unavailable.\n");
        b.append(String.format(Locale.ROOT,
                "Integrated server: longest tick body %.2f ms, longest gap between completed ticks %.2f ms (includes pauses and work outside ticks).%n",
                serverMax/1e6,gap/1e6));
        b.append(String.format(Locale.ROOT,
                "Integrated launch admissions: rack payloads=%d (%.2f ms), direct AI missiles=%d (%.2f ms). Successful spawn calls only, excludes preflight and uninstrumented launchers.%n"
                +"Flight: guidance batches=%d (%.2f ms), simulated steps=%d (physics %.2f ms, collision %.2f ms), naval burst calls=%d. Timings can overlap.%n",
                detail[CombatPerfProbe.RACK_ADMITTED-CombatPerfProbe.WIDTH],detail[CombatPerfProbe.RACK_ADMIT_NS-CombatPerfProbe.WIDTH]/1e6,
                detail[CombatPerfProbe.DIRECT_ADMITTED-CombatPerfProbe.WIDTH],detail[CombatPerfProbe.DIRECT_ADMIT_NS-CombatPerfProbe.WIDTH]/1e6,
                detail[CombatPerfProbe.GUIDANCE_BATCHES-CombatPerfProbe.WIDTH],detail[CombatPerfProbe.GUIDANCE_NS-CombatPerfProbe.WIDTH]/1e6,
                detail[CombatPerfProbe.FLIGHT_STEPS-CombatPerfProbe.WIDTH],detail[CombatPerfProbe.PHYSICS_NS-CombatPerfProbe.WIDTH]/1e6,
                detail[CombatPerfProbe.COLLISION_NS-CombatPerfProbe.WIDTH]/1e6,burst));
        b.append(String.format(Locale.ROOT,
                "Campaign logical rounds: new=%d transferred=%d step calls=%d update=%.2f ms (incl. cleanup, overlaps possible).%n"
                +"Terrain recovery: checked=%d deferred batches=%d time=%.2f ms. Deferred counts include retries.%n",
                detail[CombatPerfProbe.CAMPAIGN_NEW-CombatPerfProbe.WIDTH],detail[CombatPerfProbe.CAMPAIGN_MOVED-CombatPerfProbe.WIDTH],
                detail[CombatPerfProbe.CAMPAIGN_STEPS-CombatPerfProbe.WIDTH],detail[CombatPerfProbe.CAMPAIGN_NS-CombatPerfProbe.WIDTH]/1e6,
                detail[CombatPerfProbe.SCAR_VISITS-CombatPerfProbe.WIDTH],detail[CombatPerfProbe.SCAR_NOT_READY-CombatPerfProbe.WIDTH],
                detail[CombatPerfProbe.SCAR_NS-CombatPerfProbe.WIDTH]/1e6));
		b.append("Combat trace: PAC detonations (integrated server only)=").append(pac)
			.append(", client FX packets=").append(fx)
			.append("; combat_* CSV columns contain per-frame CPU submission times in ns (not GPU timings). Nested stores/icon times must not be summed.\n");
		long[] w = new long[m];
		for (int i = 0; i < m; i++) w[i] = at(i, C_WHOLE);
		long[] s = w.clone();
		java.util.Arrays.sort(s);
		double sum = 0;
		for (long x : s) sum += x;
		int over33 = 0, over50 = 0, over100 = 0;
		long run = 0, longestRun = 0;
		for (long x : w) {
			if (x > 33_000_000L) over33++;
			if (x > 50_000_000L) over50++;
			if (x > 100_000_000L) over100++;
			run = x > 33_000_000L ? run + x : 0;
			longestRun = Math.max(longestRun, run);
		}
		b.append(String.format(Locale.ROOT, "frames %d over %.1f s; mean %.2f ms (%.1f fps); median %.2f; P95 %.2f; P99 %.2f; P99.9 %.2f; most %.2f ms\n", m, sum / 1e9, sum / m / 1e6, m / (sum / 1e9),
			q(s, 0.5), q(s, 0.95), q(s, 0.99), q(s, 0.999), s[m - 1] / 1e6));
		b.append(String.format(Locale.ROOT, "1%% low %.1f fps, 0.1%% low %.1f fps (1000 / the mean of the slowest 1%% / 0.1%% frames' ms); lowest whole-second fps %.1f\n", low(s, 0.01), low(s, 0.001), lowestSecond(w)));
		b.append(String.format(Locale.ROOT, "spikes: >33 ms %d, >50 ms %d, >100 ms %d; longest run of frames over 33 ms %.0f ms\n", over33, over50, over100, longestRun / 1e6));
		long heapPeak = 0, heapSum = 0, gcTotal = 0;
		for (int i = 0; i < m; i++) { heapPeak = Math.max(heapPeak, at(i, C_HEAP)); heapSum += at(i, C_HEAP); gcTotal += at(i, C_GC_N); }
		long heapMax = Runtime.getRuntime().maxMemory() >> 20;
		b.append(String.format(Locale.ROOT, "heap: max %d MiB, in use mean %d / peak %d MiB (%.0f%%); legacy MXBean events %d (%.1f a second)\n",
			heapMax, heapSum / m, heapPeak, heapMax > 0 ? 100.0 * heapPeak / heapMax : 0, gcTotal, gcTotal / Math.max(1e-9, sum / 1e9)));
        appendGc(b, m);
        b.append("Air combat CSV: ir_nearest_cm = closest observed short-range missile to camera (-1 absent). ")
            .append("Stage times in us overlap. Model and trail times measure CPU submission, not GPU. ")
            .append("Server counts only on integrated worlds. Smoke/plume emissions are requests after budgeting.\n");
        air.append(b);
        appendRecovery(b, m);
		// Retain all-interval statistics for comparison. Call counts do not prove display presentation.
		long[] single = new long[m];
		int singleN = 0, multiN = 0, unknownN = 0, singleOver100 = 0;
		double singleSum = 0;
		for (int i = 0; i < m; i++) {
			long flips = at(i, C_TAIL + 7), polls = at(i, C_TAIL + 8);
			if (flips > 1 || polls > 1) multiN++;
			else if (flips == 1 && polls == 1 && w[i] > 0) {
				single[singleN++] = w[i];
				singleSum += w[i];
				if (w[i] > 100_000_000L) singleOver100++;
			} else unknownN++;
		}
		b.append(String.format(Locale.ROOT, "Raw flip/poll coverage: single flip/poll %d, multiple calls %d, incomplete/invalid %d. See render_evidence for bypassed flips.%n", singleN, multiN, unknownN));
		if (singleN > 0) {
			long[] clean = java.util.Arrays.copyOf(single, singleN);
			java.util.Arrays.sort(clean);
			b.append(String.format(Locale.ROOT, "Single-call intervals: mean rate %.2f Hz, P99 %.2f ms, slowest 1%% rate %.2f Hz, max %.2f ms, >100 ms %d%n",
				singleN * 1e9 / singleSum, q(clean, .99), low(clean, .01), clean[singleN - 1] / 1e6, singleOver100));
		}
		b.append("Tail CSV: stage offsets are relative to AFTER_SKY, flip/poll are overlapping durations, CPU is render-thread CPU time; blanks mean missing hooks. AFTER_LEVEL LOWEST is not a guarantee of no subsequent listeners.\n");
        appendCombatWindows(b,m,"Launch",CombatPerfProbe.RACK_ADMITTED,CombatPerfProbe.DIRECT_ADMITTED);
        appendCombatWindows(b,m,"Campaign new",CombatPerfProbe.CAMPAIGN_NEW,-1);
        appendCombatWindows(b,m,"Detonation",CombatPerfProbe.SAM_EVENTS,-1);
        appendCombatWindows(b,m,"FX",CombatPerfProbe.CLIENT_FX_CALLS,-1);
		b.append("slowest 20 (t s from start, whole ms | sky>solid(incl. DH) solid>transl transl>end, ms | this mod: ");
		for (int p = 0; p < DhGroundFrameClock.ALL; p++) b.append(p == 0 ? "" : ", ").append(DhGroundFrameClock.NAMES[p]);
		b.append(" ms | raw MXBean n/ms | server tick ms | mesh):\n");
		Integer[] idx = new Integer[m];
		for (int i = 0; i < m; i++) idx[i] = i;
		java.util.Arrays.sort(idx, (x, y) -> Long.compare(w[y], w[x]));
		for (int k = 0; k < Math.min(20, m); k++) {
			int i = idx[k];
			b.append(String.format(Locale.ROOT, "  %8.2f %7.1f |", at(i, C_START) / 1e9, w[i] / 1e6));
			long prev = 0;
			for (int st = 0; st < STAGES; st++) {
				long v = at(i, C_STAGE + st);
				b.append(v < 0 ? " -" : String.format(Locale.ROOT, " %.1f", (v - prev) / 1e6));
				if (v >= 0) prev = v;
			}
			b.append(String.format(Locale.ROOT, " end %.1f |", (w[i] - prev) / 1e6));
			for (int p = 0; p < DhGroundFrameClock.ALL; p++) b.append(String.format(Locale.ROOT, " %.2f", at(i, C_PART + p) / 1e6));
			long sv = at(i, C_SERVER);
			b.append(String.format(Locale.ROOT, " | %d/%d | %s | %s\n", at(i, C_GC_N), at(i, C_GC_MS), sv < 0 ? "-" : String.format(Locale.ROOT, "%.1f", sv / 1e6), at(i, C_MESH) == 1 ? "on" : "off"));
		}
		return b.toString();
	}

	/** Every frame, one line each, for the bench and the user to send back. */
    private static long detail(int i,int key) {
        return at(i,C_DETAIL+key-CombatPerfProbe.WIDTH);
    }
    private static long metric(int i,int key) {
        return key >= CombatPerfProbe.WIDTH ? detail(i,key) : at(i,C_COMBAT+key);
    }
    private static void appendCombatWindows(StringBuilder b,int m,String label,int primary,int secondary) {
        b.append(label).append(" windows: verified scene renders only. Windows can overlap across stages. GPU spans include idle. -1 means unavailable.\n");
        byte[] groups=new byte[m];
        long last=-1;
        int gaps=0;
        for(int i=0;i<m;i++){
            if(at(i,C_CONTEXT)!=0){gaps++;last=-1;groups[i]=-1;continue;}
            long t=at(i,C_START);
            if(metric(i,primary)>0 || (secondary>=0 && metric(i,secondary)>0)){
                last=t+at(i,C_WHOLE);
                for(int j=i-1;j>=0 && groups[j]==0 && t-at(j,C_START)-at(j,C_WHOLE)<=500_000_000L;j--)groups[j]=1;
            }
            if(last>=0 && t-last<=500_000_000L)groups[i]=2;
        }
        b.append("Intervals excluded by context_flags: ").append(gaps).append('\n');
        String[] names={"other","before_500ms","event_to_500ms"};
        for(int group=0;group<3;group++){
            long total=0,hud=0,icons=0,models=0,gpu=0,server=0;
            long[] times=new long[m];
            int size=0,valid=0;
            for(int i=0;i<m;i++){
                long dt=at(i,C_WHOLE);
                if(group!=groups[i] || dt<=0)continue;
                times[size++]=dt;
                total+=dt;
                hud+=at(i,C_COMBAT+CombatPerfProbe.HMD_NS);
                icons+=at(i,C_COMBAT+CombatPerfProbe.ICON_NS);
                models+=at(i,C_COMBAT+CombatPerfProbe.MODEL_NS);
                server=Math.max(server,at(i,C_COMBAT+CombatPerfProbe.SERVER_TICK_MAX_NS));
                if(at(i,C_GPU)>=0){gpu+=at(i,C_GPU);valid++;}
            }
            if(size==0){b.append(names[group]).append(" no samples\n");continue;}
            times=java.util.Arrays.copyOf(times,size);
            java.util.Arrays.sort(times);
            b.append(String.format(Locale.ROOT,"%s n=%d Hz=%.1f low1=%.1f p99_ms=%.2f mean_ms[hmd=%.2f icons=%.2f models=%.2f gpu_interval=%.2f (%d)] max_integrated_tick_ms=%.2f%n",
                names[group],size,size*1e9/total,low(times,.01),q(times,.99),hud/1e6/size,icons/1e6/size,models/1e6/size,valid==0?-1:gpu/1e6/valid,valid,server/1e6));
        }
    }

    static void writeCsv(java.nio.file.Path file) throws java.io.IOException {
		try (var writer = java.nio.file.Files.newBufferedWriter(file)) {
			csv(writer);
		}
	}

	static String csv() throws java.io.IOException {
		var text = new java.io.StringWriter();
		csv(text);
		return text.toString();
	}

	private static void csv(java.io.Writer out) throws java.io.IOException {
		new CsvSnapshot(pages,n).write(out);
	}

	// An automatic comparison detaches the page table before reusing the sampler.
	// The exporter must never see data belonging to a subsequent manual recording.
	private record CsvSnapshot(long[][] rows,int count) {
		private int frames(){return Math.min(count,CAP);}
		private long at(int i,int column){
			int slot=(count-frames()+i)%CAP;
			return rows[slot/PAGE][(slot%PAGE)*W+column];
		}
		private void write(java.io.Writer out) throws java.io.IOException {
			StringBuilder b = new StringBuilder("t_ms,whole_ms,solid_ms,transl_ms,level_ms");
			for (int p = 0; p < DhGroundFrameClock.ALL; p++) b.append(',').append(DhGroundFrameClock.NAMES[p].replace(' ', '_')).append("_ms");
			b.append(",gc_n,gc_ms,server_tick_ms,mesh,speed_est_mps,height_above_sea,from_tier,top_tier,backlog,pacer,part_draws,shader_applies,level_event_end_ms,render_end_begin_ms,render_end_done_ms,next_render_start_begin_ms,next_render_start_done_ms,flip_ms,poll_ms,flip_calls,poll_calls,render_thread_cpu_ms,level_end_events,low_cruise,cruise_pressure,colour_pending,ready_parts,truth_pending,requests_held_total,build_held_total,slow_flush_total,fence_busy_total,heap_used_mb,").append(com.yourname.radaraddon.debug.CombatPerfProbe.CSV).append(',').append(com.yourname.radaraddon.dhground.client.cloud.CumulusRenderer.LIGHT_TRACE_CSV).append(",gpu_interval_ns,gpu_sky_level_ns,gpu_level_render_end_ns,after_entities_ns,after_block_entities_ns,after_particles_ns,render_alloc_bytes,gap_2s,context_flags,render_evidence,present_completed,generated_completed,").append(CombatPerfProbe.DETAIL_CSV).append(',').append(FlightTraceGc.CSV).append(',').append(AirCombatProbe.CSV)
				.append(",request_keys_pending,build_dirty_tiers,building_tiers,resident_tiles,ground_save_ns,ground_prime_ns,ground_draw_ns,ground_objects_in_draw_ns,object_shader_reuses,ground_before_restore_ns\n");
			int m = frames();
	        b.ensureCapacity(36 * 1024);
			for (int i = 0; i < m; i++) {
				FrameDecimals.millis(b, at(i,C_START));
	            FrameDecimals.millis(b.append(','), at(i,C_WHOLE));
				for (int st = 0; st < STAGES; st++) {
					long v = at(i, C_STAGE + st);
					b.append(',');
	                if (v >= 0) FrameDecimals.millis(b, v);
				}
				for (int p = 0; p < DhGroundFrameClock.ALL; p++) FrameDecimals.millis(b.append(','), at(i,C_PART+p));
				long sv = at(i, C_SERVER);
				b.append(',').append(at(i, C_GC_N)).append(',').append(at(i, C_GC_MS)).append(',');
	            if (sv >= 0) FrameDecimals.millis(b, sv);
	            b.append(',').append(at(i,C_MESH));
				long h=at(i,C_LANDING+1);
				FrameDecimals.thousandths(b.append(','), at(i,C_LANDING));
	            b.append(',');
	            if (h != Long.MIN_VALUE) FrameDecimals.thousandths(b, h);
				for(int k=2;k<8;k++) b.append(',').append(at(i,C_LANDING+k));
				for(int k=0;k<DhGroundFrameTail.WIDTH;k++) {
					long v=at(i,C_TAIL+k);
					b.append(',');
					if(v>=0) {
						if(k==7||k==8||k==10) b.append(v);
						else FrameDecimals.millis(b, v);
					}
				}
				for(int k=0;k<DhGroundMesh.FLIGHT_TRACE_WIDTH;k++) b.append(',').append(at(i,C_FLIGHT+k));
				b.append(',').append(at(i,C_HEAP));
				for(int k=0;k<com.yourname.radaraddon.debug.CombatPerfProbe.WIDTH;k++) b.append(',').append(at(i,C_COMBAT+k));
				for(int k=0;k<com.yourname.radaraddon.dhground.client.cloud.CumulusRenderer.LIGHT_TRACE_WIDTH;k++) b.append(',').append(at(i,C_LIGHT+k));
	            for(int k=C_GPU;k<C_AIR;k++) b.append(',').append(at(i,k));
	            for(int k=C_AIR;k<C_QUEUE;k++) AirCombatProbe.append(b,at(i,k),k-C_AIR);
				for(int k=C_QUEUE;k<W;k++) b.append(',').append(at(i,k));
				b.append('\n');
				if (b.length() >= 32768) {
					out.write(b.toString());
					b.setLength(0);
				}
			}
			out.write(b.toString());
		}
	}

    // Offline only. Missing split beans (e.g. a JVM exposing just combined collectors)
    // must stay unavailable, not become a healthy-looking zero-pause recording.
    private static void appendGc(StringBuilder out, int m) {
        long[] sum = new long[FlightTraceGc.WIDTH];
        int activeLong = 0, withPause = 0, withCycle = 0;
        for (int i = 0; i < m; i++) {
            for (int j = 0; j < sum.length; j++) {
                long v = at(i, C_GC_SPLIT + j);
                sum[j] = sum[j] < 0 || v < 0 ? -1 : sum[j] + v;
            }
            if (at(i, C_CONTEXT) != 0 || at(i, C_WHOLE) <= 100_000_000L) continue;
            activeLong++;
            if (at(i, C_GC_SPLIT) > 0) withCycle++;
            if (at(i, C_GC_SPLIT + 2) > 0) withPause++;
        }
        out.append("GC MXBeans: ").append(gc == null ? "unknown" : gc.names).append('\n');
        out.append("GC split, all intervals: cycles=").append(sum[0]).append(" cycle_ms=").append(sum[1])
                .append(" pauses=").append(sum[2]).append(" pause_ms=").append(sum[3]).append('\n');
        out.append("Unflagged >100ms frames=").append(activeLong)
                .append(" with cycle counter change=").append(sum[0] < 0 ? -1 : withCycle)
                .append(" with pause counter change=").append(sum[2] < 0 ? -1 : withPause).append('\n');
        out.append("gc_n/gc_ms sum all MXBeans for compatibility. Cycles can be concurrent. -1 indicates unavailable. ")
                .append("Counter changes can overlap and describe completions, not causes. ")
                .append("MXBean pauses do not isolate safepoint entry or per-thread allocation stalls.\n");
    }

    // End-of-frame bins, not a second server clock. A delayed server completion
    // must be followed by an actual surplus, not just by a long rendered frame.
    private static void appendRecovery(StringBuilder out, int m) {
        int delayed = 0, bursts = 0, complete = 0;
        long longest = 0, worst = 0, when = 0, span = 0, server = 0, client = 0;
        boolean available = false;
        for (int i = 0; i < m; i++) {
            if (at(i, C_COMBAT + CombatPerfProbe.SERVER_TICKS) > 0) available = true;
            long gap = detail(i, CombatPerfProbe.SERVER_GAP_NS);
            if (gap < 150_000_000L || (at(i, C_CONTEXT) & ~2L) != 0) continue;
            long end = at(i, C_START) + at(i, C_WHOLE);
            // Reject any pause/menu/jump overlapping the stalled interval.
            boolean valid = true;
            for (int j = i - 1; j >= 0 && at(j, C_START) + at(j, C_WHOLE) > end - gap; j--)
                if ((at(j, C_CONTEXT) & ~2L) != 0) { valid = false; break; }
            if (!valid) continue;
            delayed++;
            longest = Math.max(longest, gap);
            long elapsed = 0, s = 0, c = 0;
            for (int j = i + 1; j < m && elapsed < 500_000_000L; j++) {
                if ((at(j, C_CONTEXT) & ~2L) != 0 || detail(j, CombatPerfProbe.SERVER_GAP_NS) >= 150_000_000L) break;
                elapsed += at(j, C_WHOLE);
                s += at(j, C_COMBAT + CombatPerfProbe.SERVER_TICKS);
                c += at(j, C_COMBAT + CombatPerfProbe.CLIENT_TICKS);
            }
            if (elapsed < 500_000_000L || elapsed > 750_000_000L) continue;
            complete++;
            long extraTicks = s - Math.max(c, (elapsed + 49_999_999L) / 50_000_000L);
            if (extraTicks < 2) continue;
            bursts++;
            if (extraTicks > worst) {
                worst = extraTicks;
                when = end;
                span = elapsed;
                server = s;
                client = c;
            }
        }
        if (!available) { out.append("Integrated recovery: no server completions observed.\n"); return; }
        out.append(String.format(Locale.ROOT, "Integrated recovery: gaps>=150ms=%d max_ms=%.2f complete_windows=%d catch_up_windows=%d%n",
                delayed, longest / 1e6, complete, bursts));
        if (worst > 0) out.append(String.format(Locale.ROOT,
                "Strongest recovery after t=%.3fs: server=%d client=%d ticks over %.1f ms, excess=%d%n",
                when / 1e9, server, client, span / 1e6, worst));
        out.append("Frame-binned estimate: >=2 extra ticks vs both 20 TPS and client over the next ~0.5s. ")
                .append("Excludes pauses, corrections, spark stop and incomplete windows. Unverified renders retained for tick counts.\n");
    }

	private static double q(long[] sorted, double p) {
		int i = (int) Math.ceil(p * sorted.length) - 1;
		return sorted[Math.max(0, Math.min(sorted.length - 1, i))] / 1e6;
	}

	/** 1000 / the mean ms of the slowest share of frames (at least one). */
	private static double low(long[] sorted, double share) {
		int k = Math.max(1, (int) Math.round(sorted.length * share));
		double sum = 0;
		for (int i = sorted.length - k; i < sorted.length; i++) sum += sorted[i];
		return 1e9 / (sum / k);
	}

	private static double lowestSecond(long[] w) {
		double lowest = Double.MAX_VALUE, acc = 0;
		int c = 0;
		for (long x : w) {
			acc += x;
			c++;
			if (acc >= 1e9) {
				lowest = Math.min(lowest, c / (acc / 1e9));
				acc = 0;
				c = 0;
			}
		}
		return lowest == Double.MAX_VALUE ? -1 : lowest;
	}
}

package com.yourname.radaraddon.client.perf;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL33C;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * GPU cost of this mod's render work, measured instead of guessed (user 10-24 "这个优化能更技术突破一点吗"): GL timestamp queries
 * around the frame and our immediate passes, read back RING frames later so the probe never waits on the GPU; and A/B runs that
 * switch one buffered feature off every other 30-frame block and compare the frame's GPU time (buffered geometry is drawn in the
 * vanilla batch, so only switching it off shows its cost). Off: every hook is a static boolean check (the /gpuprobe command was removed 10-25).
 * Top-level class, no lambdas in the render path.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class GpuProbe {
	public static final int FRAME = 0, GAME = 1, START_HOOKS = 2, END_HOOKS = 3, CONTEST = 4, TRAILS = 5, ICON_BAKE = 6;
	static final String[] SECTION = {"整帧", "原版世界+界面", "开始钩子", "结束钩子（画中画）", "争夺 HUD", "远距尾迹", "图标烘焙"};
	public static final int AB_LAUNCHERS = 0, AB_MISSILES = 1, AB_TRAILS = 2, AB_CONTEST = 3, AB_ICONS = 4, AB_VAPOR = 5;
	static final String[] FEATURE = {"launchers", "missiles", "trails", "contest", "icons", "vapor"};
	static final String[] FEATURE_ZH = {"发射架模型", "导弹模型", "导弹远距尾迹", "争夺 HUD", "舰队图标缓存", "机翼凝结云"};
	/** Results are read this many frames later; a slot still not available then is dropped, never waited on. */
	private static final int RING = 5, MARKS = 64;
	static final int BLOCK = 30;

	private static int[][] ids;
	private static final int[][] markSec = new int[RING][MARKS];
	private static final boolean[][] markEnd = new boolean[RING][MARKS];
	private static final int[] markN = new int[RING];
	private static final boolean[] slotLive = new boolean[RING];
	private static final int[] slotFeature = new int[RING];
	private static final boolean[] slotOff = new boolean[RING];
	private static final long[] slotCpu = new long[RING];
	private static final long[] open = new long[SECTION.length];
	private static final long[] dur = new long[SECTION.length];

	private static boolean on, inFrame;
	private static int slot, abMask, abFeature = -1;
	private static boolean abOff;
	private static long frame, untilNs, startedNs, cpuStart;

	private static final double[] secSum = new double[SECTION.length];
	private static final double[] secMax = new double[SECTION.length];
	private static final int[] secFrames = new int[SECTION.length];
	private static int frames, dropped;
	private static double cpuSum;
	private static final double[] onGpu = new double[FEATURE.length], offGpu = new double[FEATURE.length];
	private static final double[] onCpu = new double[FEATURE.length], offCpu = new double[FEATURE.length];
	private static final int[] onN = new int[FEATURE.length], offN = new int[FEATURE.length];

	private GpuProbe() {}

	public static boolean supported() {
		try {
			var caps = GL.getCapabilities();
			return caps.OpenGL33 || caps.GL_ARB_timer_query;
		} catch (Throwable t) {
			return false;
		}
	}

	public static boolean on() {
		return on;
	}

	/** True while an A/B run has this feature switched off for the current frame. */
	public static boolean off(int feature) {
		return abFeature == feature && abOff;
	}

	public static void begin(int section) {
		if (on && inFrame) mark(section, false);
	}

	public static void end(int section) {
		if (on && inFrame) mark(section, true);
	}

	/** Starts a run (render thread). abMask: bit per AB_ feature to A/B, 0 = timings only. */
	static boolean start(int seconds, int mask) {
		if (!supported()) return false;
		if (ids == null) {
			ids = new int[RING][MARKS];
			for (int i = 0; i < RING; i++) GL15C.glGenQueries(ids[i]);
		}
		java.util.Arrays.fill(secSum, 0);
		java.util.Arrays.fill(secMax, 0);
		java.util.Arrays.fill(secFrames, 0);
		java.util.Arrays.fill(onGpu, 0);
		java.util.Arrays.fill(offGpu, 0);
		java.util.Arrays.fill(onCpu, 0);
		java.util.Arrays.fill(offCpu, 0);
		java.util.Arrays.fill(onN, 0);
		java.util.Arrays.fill(offN, 0);
		java.util.Arrays.fill(slotLive, false);
		frames = 0;
		dropped = 0;
		flipNs = pollNs = flips = polls = flipStart = pollStart = 0;
		cpuSum = 0;
		frame = 0;
		abMask = mask;
		abFeature = -1;
		startedNs = System.nanoTime();
		untilNs = startedNs + seconds * 1_000_000_000L;
		on = true;
		return true;
	}

	static void stop() {
		if (on) finish();
	}

	private static void mark(int section, boolean end) {
		int n = markN[slot];
		if (n >= MARKS) return;
		GL33C.glQueryCounter(ids[slot][n], GL33C.GL_TIMESTAMP);
		markSec[slot][n] = section;
		markEnd[slot][n] = end;
		markN[slot] = n + 1;
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void frameStart(TickEvent.RenderTickEvent e) {
		if (!on) return;
		if (e.phase == TickEvent.Phase.START) {
			if (System.nanoTime() > untilNs) {
				finish();
				return;
			}
			frame++;
			slot = (int) (frame % RING);
			harvest(slot);
			markN[slot] = 0;
			abFeature = -1;
			abOff = false;
			if (abMask != 0) {
				long block = frame / BLOCK;
				int[] list = features(abMask);
				abFeature = list[(int) ((block / 2) % list.length)];
				abOff = (block & 1) == 0;
			}
			slotFeature[slot] = abFeature;
			slotOff[slot] = abOff;
			inFrame = true;
			cpuStart = System.nanoTime();
			mark(FRAME, false);
			mark(START_HOOKS, false);
		} else if (inFrame) {
			mark(GAME, true);
			mark(END_HOOKS, false);
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void frameEnd(TickEvent.RenderTickEvent e) {
		if (!on || !inFrame) return;
		if (e.phase == TickEvent.Phase.START) {
			mark(START_HOOKS, true);
			mark(GAME, false);
		} else {
			mark(END_HOOKS, true);
			mark(FRAME, true);
			slotCpu[slot] = System.nanoTime() - cpuStart;
			slotLive[slot] = true;
			inFrame = false;
		}
	}

	/**
	 * Present split (user 10-25: a laptop already on the discrete GPU at 25 FPS; hitch: a third of each frame in glfwPollEvents +
	 * glfwSwapBuffers while the GPU was busy 18 %): RenderSystem.flipFrame and the window/input message pump inside it timed apart
	 * (MixinRenderSystemFlipProbe). Render thread only; a static check while no run is on.
	 */
	private static long flipStart, pollStart, flipNs, pollNs, flips, polls;

	public static void flipBegin() {
		com.yourname.radaraddon.dhground.client.DhGroundFrameTail.flipBegin();
		if (on) flipStart = System.nanoTime();
	}

	public static void flipEnd() {
		com.yourname.radaraddon.dhground.client.DhGroundFrameTail.flipEnd();
		if (on && flipStart != 0) {
			flipNs += System.nanoTime() - flipStart;
			flips++;
			flipStart = 0;
		}
	}

	public static void pollBegin() {
		com.yourname.radaraddon.dhground.client.DhGroundFrameTail.pollBegin();
		if (on) pollStart = System.nanoTime();
	}

	public static void pollEnd() {
		com.yourname.radaraddon.dhground.client.DhGroundFrameTail.pollEnd();
		if (on && pollStart != 0) {
			pollNs += System.nanoTime() - pollStart;
			polls++;
			pollStart = 0;
		}
	}

	private static int[] features(int mask) {
		int n = Integer.bitCount(mask), k = 0;
		int[] out = new int[n];
		for (int i = 0; i < FEATURE.length; i++) if ((mask & (1 << i)) != 0) out[k++] = i;
		return out;
	}

	private static void harvest(int s) {
		if (!slotLive[s]) return;
		slotLive[s] = false;
		int n = markN[s];
		if (n == 0) return;
		if (GL15C.glGetQueryObjecti(ids[s][n - 1], GL15C.GL_QUERY_RESULT_AVAILABLE) == 0) {
			dropped++;
			return;
		}
		java.util.Arrays.fill(open, -1);
		java.util.Arrays.fill(dur, -1);
		for (int i = 0; i < n; i++) {
			long ts = GL33C.glGetQueryObjecti64(ids[s][i], GL15C.GL_QUERY_RESULT);
			int sec = markSec[s][i];
			if (!markEnd[s][i]) open[sec] = ts;
			else if (open[sec] >= 0) {
				dur[sec] = Math.max(0, dur[sec]) + (ts - open[sec]);
				open[sec] = -1;
			}
		}
		frames++;
		double cpu = slotCpu[s] / 1e6;
		cpuSum += cpu;
		for (int i = 0; i < SECTION.length; i++) {
			if (dur[i] < 0) continue;
			double ms = dur[i] / 1e6;
			secSum[i] += ms;
			secMax[i] = Math.max(secMax[i], ms);
			secFrames[i]++;
		}
		int f = slotFeature[s];
		if (f >= 0 && dur[FRAME] >= 0) {
			double gpu = dur[FRAME] / 1e6;
			if (slotOff[s]) {
				offGpu[f] += gpu;
				offCpu[f] += cpu;
				offN[f]++;
			} else {
				onGpu[f] += gpu;
				onCpu[f] += cpu;
				onN[f]++;
			}
		}
	}

	private static void finish() {
		for (int i = 1; i <= RING; i++) harvest((slot + i) % RING); // what the GPU has finished by now
		on = false;
		inFrame = false;
		abFeature = -1;
		abOff = false;
		List<String> out = report((System.nanoTime() - startedNs) / 1e9);
		Minecraft mc = Minecraft.getInstance();
		for (String line : out) {
			RadarAddonMod.LOGGER.info("[radaraddon] gpuprobe {}", line.replaceAll("§.", ""));
			if (mc.player != null) mc.gui.getChat().addMessage(Component.literal(line));
		}
	}

	static List<String> report(double seconds) {
		List<String> out = new ArrayList<>();
		out.add(String.format(Locale.ROOT, "§eGPU 探针 %.1f s：%d 帧（未及时返回丢弃 %d）", seconds, frames, dropped));
		if (frames == 0) return out;
		out.addAll(verdict(seconds * 1000 / Math.max(1, frames + dropped), cpuSum / frames, secSum[FRAME] / frames));
		if (flips > 0) out.addAll(present(flipNs / 1e6 / flips, pollNs / 1e6 / flips, polls / (double) flips));
		for (int i = 0; i < SECTION.length; i++) {
			if (secFrames[i] == 0) continue;
			out.add(String.format(Locale.ROOT, "§f%s§7：GPU 平均 %.3f ms，最大 %.2f ms（%d 帧）",
					SECTION[i], secSum[i] / frames, secMax[i], secFrames[i]));
		}
		for (int f = 0; f < FEATURE.length; f++) {
			if (onN[f] == 0 && offN[f] == 0) continue;
			if (onN[f] == 0 || offN[f] == 0) {
				out.add("§f" + FEATURE_ZH[f] + "§7：样本不足（开 " + onN[f] + " / 关 " + offN[f] + " 帧）");
				continue;
			}
			double a = onGpu[f] / onN[f], b = offGpu[f] / offN[f];
			out.add(String.format(Locale.ROOT, "§fA/B %s§7：开 %.2f ms / 关 %.2f ms → GPU 占 %.2f ms（%.1f%%），CPU %.2f→%.2f ms（开 %d / 关 %d 帧）",
					FEATURE_ZH[f], a, b, a - b, a > 0 ? 100 * (a - b) / a : 0, onCpu[f] / onN[f], offCpu[f] / offN[f], onN[f], offN[f]));
		}
		return out;
	}

	/**
	 * Which side limits the frame. The render CPU time is START to END of the render tick; the GPU frame is the same span on the
	 * GPU. A GPU frame well under the CPU one means the GPU waits on the CPU; a GPU frame close to the whole frame interval means
	 * the CPU waits on the GPU (spark 10-24: 56 % of the client thread waiting on the GPU, with shaders, in a fight).
	 */
	/** Frame hand-off: message pump (input and window events) vs giving the frame to the driver (swap: vsync, driver frame cap, queue). */
	static List<String> present(double flipMs, double pollMs, double pollsPerFrame) {
		List<String> out = new ArrayList<>();
		double swapMs = Math.max(0, flipMs - pollMs);
		out.add(String.format(Locale.ROOT, "§f交画面§7：%.2f ms/帧 = 处理输入/窗口消息 %.2f ms（每帧 %.1f 次）+ 交给驱动 %.2f ms", flipMs, pollMs, pollsPerFrame, swapMs));
		if (pollMs >= 2) out.add("§c输入/窗口消息处理慢：鼠标回报率 4000/8000 Hz 改 1000 Hz，退出 RGB/宏/录屏叠加软件后再测；看鼠标静止时帧数是否明显回升");
		if (swapMs >= 3) out.add("§c驱动在交画面时等待：游戏内关垂直同步、最大帧率调无限；N 卡面板关'最大帧速率'、'垂直同步'、'低延迟模式'，关 Whisper/电池优化");
		return out;
	}

	static List<String> verdict(double intervalMs, double cpuMs, double gpuMs) {
		List<String> out = new ArrayList<>();
		out.add(String.format(Locale.ROOT, "§7帧间隔 %.2f ms（%.0f FPS），渲染段 CPU %.2f ms，整帧 GPU %.2f ms", intervalMs, 1000 / intervalMs, cpuMs, gpuMs));
		if (gpuMs >= .85 * intervalMs) out.add("§c瓶颈：GPU（显卡整帧都在忙，减画面负载才有用）");
		else if (gpuMs < .6 * cpuMs) out.add(String.format(Locale.ROOT, "§a瓶颈：CPU（显卡每帧只忙 %.0f%%，其余在等 CPU 提交）", 100 * gpuMs / intervalMs));
		else out.add("§e瓶颈不明显：CPU 与 GPU 都未打满，剩余时间在逻辑 tick / 交换缓冲");
		return out;
	}

	static int feature(String name) {
		for (int i = 0; i < FEATURE.length; i++) if (FEATURE[i].equals(name)) return i;
		return -1;
	}
}

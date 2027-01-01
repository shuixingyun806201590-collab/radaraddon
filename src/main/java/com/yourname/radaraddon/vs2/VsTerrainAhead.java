package com.yourname.radaraddon.vs2;

import com.mojang.brigadier.context.CommandContext;
import com.yourname.radaraddon.RadarAddonMod;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import org.valkyrienskies.core.api.ships.LoadedServerShip;
import org.valkyrienskies.core.apigame.VSCore;
import org.valkyrienskies.core.apigame.world.chunks.BlockType;
import org.valkyrienskies.core.apigame.world.chunks.BlockTypes;
import org.valkyrienskies.core.apigame.world.chunks.TerrainUpdate;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * VSPEED-2: a fast ship's physics is given the ground ahead of it without waiting for the chunks.
 * <p>
 * Valkyrien Skies takes every section of the world it has not been given for solid (so that nothing falls out of the
 * world), and it is given a chunk only once that chunk ticks. A ship that flies faster than chunks are loaded or made
 * runs into that wall at every chunk border, however empty the sky is there (VSPEED-1, measured in the container: a
 * ship set to 250 m/s at height 200 made 21 to 33 m/s and was stopped dead hundreds of times). Loading the chunks
 * sooner only moves the wall: ground that is not generated yet is made at a dozen chunks a second.
 * <p>
 * Here, every tick, for every loaded ship that is fast: the columns its hull's box will lie over in the next seconds
 * ({@link VsAheadMath#lane}); each of them that VS has not been given by the game, and that we have not given down to
 * where the hull can come, is worked out by {@link VsAheadProxy} on our own threads from the world's generator alone,
 * and given to VS through the same door the game uses ({@code addTerrainUpdates}). When the real chunk comes to tick,
 * VS gives all its sections anew and ours are replaced; when VS lets it go again, with all its sections, a ship that
 * still needs the column gets ours again. A column no fast ship has needed for a while, and that VS never took, is
 * taken out of the physics again. No chunk is loaded or made for any of this, no ticket is held, nothing is slowed.
 * <p>
 * What a ship meets there is the bare shape of the generator's ground (see VsAheadProxy), until the real chunk comes.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class VsTerrainAhead {
	private static final Map<ResourceKey<Level>, VsAheadWorld> WORLDS = new HashMap<>();
	private static final int WAITING = 1024;
	private static final boolean PREPARE_DENSE = !Boolean.getBoolean("radar.vspeed.noPrepareDense");
	// Experimental: paired synthetic stress shows regressions when deeper jobs crowd urgent shallow jobs.
	private static final boolean COALESCE_LOW = Boolean.getBoolean("radar.vspeed.opt.verticalCoalesce")
		&& !Boolean.getBoolean("radar.vspeed.opt.noVerticalCoalesce");
	private static final int COALESCE_TICKS = 10;
	private static final boolean UNIFORM_SUBMIT = !Boolean.getBoolean("radar.vspeed.opt.noUniformSubmit");
	// An extra scan may cost more than the original combined loop on sparse sections.
	private static final boolean TOP_SCAN = Boolean.getBoolean("radar.vspeed.opt.topScan");
	private static final AtomicInteger COMPLAINTS = new AtomicInteger();
	/** A ship that was fast is followed for this many ticks after (its own surroundings only). */
	/** A ship that was fast and is not is followed this long (its own surroundings): with keepTicks at its 200 and the sweep once a second, what was given for it is taken back within 40 s of its stop. */
	private static final int LINGER_TICKS = 560;
	private static java.util.concurrent.ThreadPoolExecutor pool;
	private static int poolThreads;
	private static Field known;
	private static boolean knownTried;

	private VsTerrainAhead() {
	}

	@SubscribeEvent
	public static void onLevelTick(TickEvent.LevelTickEvent e) {
		if (e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel level)) return;
		ResourceKey<Level> key = level.dimension();
		VsAheadWorld w = WORLDS.get(key);
		if (w != null && w.level.get() != level) {
			cancelQueued(w);
			WORLDS.remove(key);
			w = null;
		}
		if (w != null && w.retiring) {
			if (level.getGameTime() >= w.retireRetryAt) letGo(level, w);
			return;
		}
		if (!VsAheadConfig.terrain() || !VsPhysics.isLiveLevel(level)) {
			if (w != null) letGo(level, w);
			return;
		}
		try {
			if (w == null) {
				if (!anyFast(level)) return;
				w = new VsAheadWorld(level);
				WORLDS.put(key, w);
			}
			long tick = level.getGameTime();
			VsAheadTickSample sample=jdk.jfr.FlightRecorder.isInitialized() && VsAheadTickSample.enabled()
				? VsAheadTickSample.start(key.location().toString(),tick,w.pending) : null;
			long preparedBefore=w.preparedSections, inlineBefore=w.inlineSections;
			long start=System.nanoTime(), afterGive=0, afterAsk=0;
			boolean completed=false;
			try {
				give(level, w, tick);
				afterGive=System.nanoTime();
				ask(level, w, tick);
				afterAsk=System.nanoTime();
				w.giveMaxNs=Math.max(w.giveMaxNs,afterGive-start);
				w.askMaxNs=Math.max(w.askMaxNs,afterAsk-afterGive);
				if (tick % 20 == 0) sweep(level, w, tick);
				completed=true;
			} finally {
				if(sample!=null) {
					long end=System.nanoTime();
					sample.giveMs=((afterGive==0?end:afterGive)-start)/1e6;
					sample.askMs=afterGive==0?0:((afterAsk==0?end:afterAsk)-afterGive)/1e6;
					sample.sweepMs=afterAsk==0?0:(end-afterAsk)/1e6;
					sample.pendingAfter=w.pending; sample.fastShips=w.fastShips; sample.urgentMissing=w.urgentMissing;
					sample.workerSections=w.preparedSections-preparedBefore; sample.inlineSections=w.inlineSections-inlineBefore;
					sample.failed=!completed; sample.end(); sample.commit();
				}
			}
		} catch (Throwable t) {
			complain("the tick of " + key.location(), t);
		}
	}

	private static boolean anyFast(ServerLevel level) {
		double on = VsAheadConfig.onSpeed();
		for (LoadedServerShip ship : VSGameUtilsKt.getShipObjectWorld(level).getLoadedShips()) {
			Vec3 v = VsPhysics.linearVelocity(ship);
			if (v.x() * v.x() + v.z() * v.z() >= on * on) return true;
		}
		return false;
	}

	/** What the threads have worked out goes to VS. */
	private static void give(ServerLevel level, VsAheadWorld w, long tick) {
		if (w.ready.isEmpty()) return;
		Map<?,?> live=knownChunks(level);
		VSCore core = null;
		List<TerrainUpdate> ups = null;
		int top = w.proxy.topSection();
		List<VsAheadHeld> accepted = new ArrayList<>();
		List<int[]> heights = new ArrayList<>();
		long empty=0, denseCount=0;
		long buildStart=System.nanoTime();
		for (VsAheadColumn r; (r = w.ready.poll()) != null; ) {
			try {
				if(r.prepareNs>0) w.prepareTime.add(r.prepareNs);
				w.pending--;
				w.jobs++;
				w.jobNanos += r.nanos;
				if (r.dense.length > 0) {
					w.fullJobs++;
					w.fullNanos += r.nanos;
				}
				if (r.nanos > w.worstNanos) w.worstNanos = r.nanos;
				VsAheadHeld h = w.held.get(ChunkPos.asLong(r.cx, r.cz));
				if (h == null) continue;
				if (h.job!=null) w.queueTime.add(h.job.queueNs);
				w.readyTime.add(Math.max(0L,System.nanoTime()-r.readyNs));
				if (!r.failed && r.fillNs>0) { w.fillTime.add(r.fillNs); w.classifyTime.add(r.classifyNs); }
				h.pending = false;
				h.job = null;
				h.request = null;
				if (r.failed) {
					w.failed++;
					h.retry = tick + 200;
					continue;
				}
				if (knownToVs(level, live, r.cx, r.cz)) {
					h.have = top + 1;
					h.top = VsAheadHeld.NONE;
					continue;
				}
				// Real terrain may have replaced and then released the previous upper interval while this job ran.
				if (!VsAheadRequest.covers(r.low, r.firstEmpty, r.dense.length, h.have, top)) {
					w.incompleteRetry++;
					continue;
				}
				if (core == null) {
					core = VSGameUtilsKt.getVsCore();
					ups = new ArrayList<>();
				}
				BlockTypes kinds = core.getBlockTypes();
				BlockType air = kinds.getAir(), solid = kinds.getSolid(), water = kinds.getWater(), lava = kinds.getLava();
				int highest=h.top;
				for (int sy = r.low; sy <= Math.min(h.have - 1, top); sy++) {
					byte[] dense = sy >= r.firstEmpty || sy - r.low >= r.dense.length ? null : r.dense[sy - r.low];
					if (sy < r.firstEmpty && dense == null) continue;
					if (dense == null || dense.length == 1 && dense[0] == VsAheadColumn.AIR) {
						ups.add(core.newEmptyVoxelShapeUpdate(r.cx, sy, r.cz, true));
						empty++;
						continue;
					}
					int sectionIndex=sy-r.low;
					if(r.prepared!=null && r.prepared.updates[sectionIndex]!=null) {
						ups.add(r.prepared.updates[sectionIndex]);
						highest=Math.max(highest,r.prepared.highest[sectionIndex]);
						denseCount++; w.preparedSections++;
						continue;
					}
					w.inlineSections++;
					TerrainUpdate.Builder b = core.newDenseTerrainUpdateBuilder(r.cx, sy, r.cz);
					if (UNIFORM_SUBMIT && dense.length==1) {
						BlockType type=dense[0]==VsAheadColumn.SOLID ? solid : dense[0]==VsAheadColumn.WATER ? water : dense[0]==VsAheadColumn.LAVA ? lava : air;
						for(int y=0;y<16;y++) for(int z=0;z<16;z++) for(int x=0;x<16;x++) b.addBlock(x,y,z,type);
						if(dense[0]!=VsAheadColumn.AIR) highest=Math.max(highest,(sy<<4)+15);
					} else {
						if (TOP_SCAN && dense.length>1 && (sy<<4)+15>highest) {
							int y=VsAheadTiming.highest(dense);
							if(y>=0) highest=Math.max(highest,(sy<<4)+y);
						}
					for (int y = 0; y < 16; y++) {
						for (int z = 0; z < 16; z++) {
							for (int x = 0; x < 16; x++) {
								byte k = dense.length==1 ? dense[0] : dense[x + 16 * z + 256 * y];
								b.addBlock(x, y, z, k == VsAheadColumn.SOLID ? solid : k == VsAheadColumn.WATER ? water : k == VsAheadColumn.LAVA ? lava : air);
								if ((!TOP_SCAN || dense.length==1) && k!=VsAheadColumn.AIR && (sy<<4)+y>highest) highest=(sy<<4)+y;
							}
						}
					}
					}
					ups.add(b.build());
					denseCount++;
				}
				accepted.add(h);
				heights.add(new int[]{r.low, highest});
			} finally { if(r.prepared!=null) r.prepared.release(); }
		}
		// A failed submission must not mark collision terrain as delivered.
		// The next ask can retry all consumed columns without changing their shape.
		w.buildTime.add(System.nanoTime()-buildStart);
		if (ups != null && !ups.isEmpty()) {
			long submitStart=System.nanoTime();
			try { VSGameUtilsKt.getShipObjectWorld(level).addTerrainUpdates(VSGameUtilsKt.getDimensionId(level), ups); }
			finally { w.submitTime.add(System.nanoTime()-submitStart); }
		}
		for(int i=0;i<accepted.size();i++){
			VsAheadHeld h=accepted.get(i);
			int[] values=heights.get(i);
			h.have=Math.min(h.have,values[0]);
			h.top=values[1];
			w.given++;
		}
		w.sectionsEmpty+=empty;
		w.sectionsDense+=denseCount;
	}

	/**
	 * Every fast ship's lane: what is missing of it is asked for within the tick's allowance, the nearest first and the
	 * ships in turn (one column of each, then the next of each: with the allowance spent ship by ship, the first ship's
	 * far end was served before the second ship's own column, and all but the first ran into the wall).
	 * <p>
	 * A ship that was fast a moment ago and is not now is kept too, its own surroundings only: stopped dead by ground
	 * it was never given, it stands in "solid" and can never be fast again unless it is given what is about it.
	 */
	private static void ask(ServerLevel level, VsAheadWorld w, long tick) {
		double on = VsAheadConfig.onSpeed(), seconds = VsAheadConfig.seconds(), most = VsAheadConfig.maxAhead();
		int allowance = VsAheadConfig.perTick(), margin = VsAheadConfig.margin(), top = w.proxy.topSection(), bottom = w.proxy.bottomSection();
		int ships = 0, fast = 0, longest = 0, hot = 0, queueEdits=32;
		Map<?,?> live=knownChunks(level);
		java.util.concurrent.ThreadPoolExecutor workers=null;
		double tooFast = VsAheadConfig.noNewSpeed();
		double gateSpeed = Math.max(on, VsAheadConfig.riderSpeed());
		for (LoadedServerShip ship : VSGameUtilsKt.getShipObjectWorld(level).getLoadedShips()) {
			if (ship.isStatic()) continue;
			Vec3 v = VsPhysics.linearVelocity(ship);
			boolean isFast = v.x() * v.x() + v.z() * v.z() >= on * on;
			if (isFast) w.lastFast.put(ship.getId(), tick);
			if (isFast && v.x() * v.x() + v.z() * v.z() >= tooFast * tooFast) w.lastTooFast.put(ship.getId(), tick);
			else if (tick - w.lastFast.getOrDefault(ship.getId(), Long.MIN_VALUE / 2) > LINGER_TICKS) continue;
			AABB box = VsPhysics.worldBounds(ship);
			if (box == null || !Double.isFinite(box.minX) || !Double.isFinite(box.maxX) || box.maxX - box.minX > 2048 || box.maxZ - box.minZ > 2048) continue;
			if (isFast) fast++;
			// ("hot" for the gate: as fast as what counts as carried fast there)
			if (isFast && v.x() * v.x() + v.z() * v.z() >= gateSpeed * gateSpeed) {
				if (2 * hot + 1 >= w.hot.length) w.hot = java.util.Arrays.copyOf(w.hot, w.hot.length * 2);
				w.hot[2 * hot] = (int) Math.floor(0.5 * (box.minX + box.maxX)) >> 4;
				w.hot[2 * hot + 1] = (int) Math.floor(0.5 * (box.minZ + box.maxZ)) >> 4;
				hot++;
			}
			if (ships == w.lanes.size()) w.lanes.add(new long[4096]);
			if (ships >= w.laneCount.length) {
				w.laneCount = java.util.Arrays.copyOf(w.laneCount, ships * 2 + 8);
				w.laneLow = java.util.Arrays.copyOf(w.laneLow, ships * 2 + 8);
				w.laneFast = java.util.Arrays.copyOf(w.laneFast, ships * 2 + 8);
				w.coveredLane = java.util.Arrays.copyOf(w.coveredLane, ships * 2 + 8);
			}
			// (not fast now: no heading to go by, the hull's box with two chunks about it)
			int n = isFast ? VsAheadMath.lane(box.minX, box.minZ, box.maxX, box.maxZ, v.x(), v.z(), seconds, 64, most, 6, w.lanes.get(ships))
					: VsAheadMath.lane(box.minX, box.minZ, box.maxX, box.maxZ, 0, 0, 0, 0, 0, 32, w.lanes.get(ships));
			int lowSection = VsAheadMath.lowestSection(box.minY, v.y(), seconds, 24, bottom);
			w.coveredLane[ships] = isFast && n > 0 && lowSection <= top ? ship.getId() : 0;
			w.laneCount[ships] = n;
			w.laneFast[ships] = isFast;
			w.laneLow[ships] = lowSection;
			longest = Math.max(longest, n);
			ships++;
		}
		w.fastShips = fast;
		w.urgentMissing=0;
		if (hot > 0 || w.hadHot) com.yourname.radaraddon.world.RiderChunkGate.fastShips(level.dimension().hashCode(), w.hot, 2 * hot);
		w.hadHot = hot > 0;
		for (int i = 0; i < longest; i++) {
			for (int k = 0; k < ships; k++) {
				if (i >= w.laneCount[k]) continue;
				long key = w.lanes.get(k)[i];
				int cx = VsAheadMath.keyX(key), cz = VsAheadMath.keyZ(key), low = w.laneLow[k];
				VsAheadHeld h = w.held.get(key);
				if (h == null) {
					h = new VsAheadHeld(top + 1, tick);
					w.held.put(key, h);
				}
				h.wanted = tick;
				if (knownToVs(level, live, cx, cz)) {
					// (VS has the real chunk, all its sections: ours, if any, are replaced, and go when VS lets the chunk go)
					h.have = top + 1;
					h.top = VsAheadHeld.NONE;
					if (queueEdits>0 && h.pending && h.job!=null) {
						queueEdits--;
						if(h.job.cancelQueued()) { h.job=null; h.request=null; h.pending=false; w.pending--; w.cancelledQueued++; }
					}
					continue;
				}
				if (h.have <= low) continue;
				long due = w.laneFast[k] ? tick + (long) (i * seconds * 20.0 / Math.max(1, w.laneCount[k])) : tick;
				if (due-tick<=20) w.urgentMissing++;
				if (due-tick<=5) w.coveredLane[k]=0;
				if (h.pending) {
					if (COALESCE_LOW && due-tick<=COALESCE_TICKS && h.request!=null && h.request.lower(low)) w.coalescedLow++;
					if (queueEdits>0 && h.job!=null && h.job.shouldPromote(due)) {
						queueEdits--;
						if(h.job.promote(due)) w.promoted++;
					}
					continue;
				}
				if (tick < h.retry || allowance <= 0) continue;
				// When its ship is there: the lane is `seconds` of flight long, its columns the nearest first. (A ship that is
				// not fast stands in what it asks for: at once.) No more than WAITING are out at a time, but for those due
				// within a second: they may not be kept back by a far end waiting.
				if (w.pending >= (due - tick <= 20 ? 2 * WAITING : WAITING)) continue;
				// No change for the near corridor, already queued work, or
				// a deeper request for an existing column. A denied outer
				// request is reconsidered each tick and ages into urgent work.
				if (due - tick > 20 && h.have > top) {
					var budget = com.yourname.radaraddon.world.BackgroundBudget.LIVE;
					if (w.pending >= budget.farJobs(WAITING)
							|| !budget.admit(low > top ? 4096L : 128L << 10)) continue;
				}
				h.pending = true;
				w.pending++;
				w.asked++;
				allowance--;
				VsAheadProxy proxy = w.proxy;
				VsAheadWorld to = w;
				int have = h.have;
				VsAheadRequest request=COALESCE_LOW ? new VsAheadRequest(low) : null;
				VsAheadJob job=new VsAheadJob(due, w.jobs2++, () -> {
					VsAheadColumn result=proxy.column(cx, cz, request==null ? low : request.claim(), have, margin);
					if(PREPARE_DENSE) try { to.preparation.prepare(result); }
					catch(RuntimeException | LinkageError failure) { complain("background collision assembly; original path retained",failure); }
					result.readyNs=System.nanoTime();
					to.ready.add(result);
				});
				h.request=request;
				h.job=job;
				try {
					if(workers==null)workers=pool();
					job.submit(workers);
				} catch (RuntimeException ex) {
					h.job=null;
					h.request=null;
					h.pending=false;
					w.pending--;
					h.retry=tick+1;
					throw ex;
				}
			}
		}
		for (int k=0;k<ships;k++) if (w.coveredLane[k]>0) w.coveredAt.put(w.coveredLane[k],tick);
		w.urgentPeak=Math.max(w.urgentPeak,w.urgentMissing);
		if (tick % 200 == 0) {
			long now = tick;
			w.coveredAt.values().removeIf(t -> now - t > 2);
			w.lastFast.values().removeIf(t -> now - t > LINGER_TICKS);
			w.lastTooFast.values().removeIf(t -> now - t > LINGER_TICKS);
		}
	}

	/** Columns nobody has needed for a while: ours are taken out of the physics again; VS's are VS's. */
	private static void sweep(ServerLevel level, VsAheadWorld w, long tick) {
		Map<?,?> live=knownChunks(level);
		int keep = VsAheadConfig.keepTicks(), top = w.proxy.topSection(), cancels=64;
		VSCore core = VSGameUtilsKt.getVsCore();
		List<TerrainUpdate> ups = new ArrayList<>();
		it.unimi.dsi.fastutil.longs.LongArrayList deletes = new it.unimi.dsi.fastutil.longs.LongArrayList();
		for (ObjectIterator<Long2ObjectMap.Entry<VsAheadHeld>> it = w.held.long2ObjectEntrySet().fastIterator(); it.hasNext(); ) {
			Long2ObjectMap.Entry<VsAheadHeld> e = it.next();
			VsAheadHeld h = e.getValue();
			// Obsolete queued work should not outrank the next ship's path.
			if (cancels>0 && h.pending && tick-h.wanted>20 && h.job!=null) {
				cancels--;
				if(h.job.cancelQueued()) { h.pending=false; h.job=null; h.request=null; w.pending--; w.cancelledQueued++; }
			}
			if (h.pending || tick - h.wanted <= keep) continue;
			int cx = VsAheadMath.keyX(e.getLongKey()), cz = VsAheadMath.keyZ(e.getLongKey());
			if (knownToVs(level, live, cx, cz)) w.takenByVs++;
			else if (h.have <= top) {
				for (int sy = h.have; sy <= top; sy++) ups.add(core.newDeleteTerrainUpdate(cx, sy, cz));
				// Keep ownership until the delete batch has been accepted. A failure can retry on the next sweep.
				deletes.add(e.getLongKey());
				continue;
			}
			it.remove();
		}
		if (!ups.isEmpty()) VSGameUtilsKt.getShipObjectWorld(level).addTerrainUpdates(VSGameUtilsKt.getDimensionId(level), ups);
		for (int i=0;i<deletes.size();i++) { w.held.remove(deletes.getLong(i)); w.removed++; }
		if (w.held.isEmpty() && w.pending == 0 && w.fastShips == 0 && w.lastFast.isEmpty()) WORLDS.remove(level.dimension());
	}

	/** Switched off, or the world is not VS's any more: what we gave is taken back. */
	private static void cancelQueued(VsAheadWorld w) {
		for (VsAheadHeld h : w.held.values()) if(h.job!=null && h.job.cancelQueued()) {
			h.job=null; h.request=null; h.pending=false; w.pending--; w.cancelledQueued++;
		}
	}

	private static void letGo(ServerLevel level, VsAheadWorld w) {
		w.retiring=true;
		w.fastShips=0;
		w.urgentMissing=0;
		cancelQueued(w);
		com.yourname.radaraddon.world.RiderChunkGate.fastShips(level.dimension().hashCode(), w.hot, 0);
		try {
			if (VsPhysics.isLiveLevel(level)) {
				for (VsAheadHeld h : w.held.values()) h.wanted = Long.MIN_VALUE / 2;
				for (VsAheadHeld h : w.held.values()) h.pending = false;
				sweep(level, w, level.getGameTime());
			}
		} catch (Throwable t) {
			complain("letting go", t);
			w.retireRetryAt=level.getGameTime()+20;
			// Retry cleanup before permitting a fresh world state. Old running workers publish only into this retired object.
			return;
		}
		WORLDS.remove(level.dimension());
	}

	/**
	 * Has VS been given this chunk by the game? VS keeps the chunks it has turned into terrain in a map on the level
	 * (its mixin's own field). Where that cannot be read: a chunk that is loaded and ticks blocks counts as given
	 * (VS's own rule is "its ticking future is done and it has a ticket").
	 */
	private static Map<?,?> knownChunks(ServerLevel level) {
		try {
			if (!knownTried) {
				knownTried = true;
				for (Class<?> c = level.getClass(); c != null && known == null; c = c.getSuperclass()) {
					for (Field f : c.getDeclaredFields()) {
						if (f.getName().endsWith("knownChunks") && Map.class.isAssignableFrom(f.getType())) {
							f.setAccessible(true);
							known = f;
						}
					}
				}
				if (known == null) RadarAddonMod.LOGGER.warn("[VsTerrainAhead] VS's own list of the chunks it has taken was not found on the level; going by loaded and ticking chunks instead");
			}
			if (known != null) return (Map<?, ?>) known.get(level);
		} catch (IllegalAccessException | RuntimeException e) {
			complain("reading VS's list of chunks", e);
		}
		return null;
	}
	private static boolean knownToVs(ServerLevel level,Map<?,?> live,int cx,int cz){
		// The map itself stays live. No result survives the current lookup.
		if(live!=null)return live.containsKey(new ChunkPos(cx,cz));
		return level.getChunkSource().getChunkNow(cx, cz) != null && level.shouldTickBlocksAt(ChunkPos.asLong(cx, cz));
	}

	private static synchronized java.util.concurrent.ThreadPoolExecutor pool() {
		int want = VsAheadConfig.threads();
		if (pool == null || poolThreads != want) {
			if (pool != null) pool.shutdown();
			AtomicInteger n = new AtomicInteger();
			// (short jobs a ship is waiting on, a little over the world generation's long ones: where the machine heeds it.
			// The queue hands out what is due first: see VsAheadJob.)
			pool = new java.util.concurrent.ThreadPoolExecutor(want, want, 0L, java.util.concurrent.TimeUnit.MILLISECONDS, new java.util.concurrent.PriorityBlockingQueue<>(), r -> {
				Thread t = new Thread(r, "radaraddon-terrain-ahead-" + n.incrementAndGet());
				t.setDaemon(true);
				t.setPriority(Thread.NORM_PRIORITY - 1);
				return t;
			});
			poolThreads = want;
		}
		return pool;
	}

	static void complain(String where, Throwable t) {
		int n = COMPLAINTS.incrementAndGet();
		if (n <= 5) RadarAddonMod.LOGGER.error("[VsTerrainAhead] {} failed{}", where, n == 5 ? " (not said again)" : "", t);
	}

	@SubscribeEvent
	public static void onLevelUnload(LevelEvent.Unload e) {
		if (e.getLevel() instanceof ServerLevel level) {
			VsAheadWorld old=WORLDS.remove(level.dimension());
			if(old!=null) cancelQueued(old);
			com.yourname.radaraddon.world.RiderChunkGate.fastShips(level.dimension().hashCode(), new int[0], 0);
		}
	}

	@SubscribeEvent
	public static synchronized void onServerStopped(ServerStoppedEvent e) {
		VsDenseScratch.clear();
		WORLDS.clear();
		if (pool != null) {
			pool.shutdownNow();
			pool = null;
		}
		known = null;
		knownTried = false;
	}

	@SubscribeEvent
	public static void onCommands(RegisterCommandsEvent e) {
		e.getDispatcher().register(Commands.literal("radar_vsahead").requires(s -> s.hasPermission(2)).executes(VsTerrainAhead::status));
	}

	private static int status(CommandContext<CommandSourceStack> ctx) {
		CommandSourceStack src = ctx.getSource();
		String head = String.format(Locale.ROOT, "[VsAhead] terrain ahead %s (ships from %.0f m/s, %.1f s ahead); riders do not wait %s (from %.0f m/s): %d reads answered without waiting, %d fast players now; requests from other threads out now %d, reads not answered by place because of them %d; chunks on their way left to vanilla %d",
				VsAheadConfig.terrain() ? "on" : "off", VsAheadConfig.onSpeed(), VsAheadConfig.seconds(), VsAheadConfig.riders() ? "on" : "off", VsAheadConfig.riderSpeed(), com.yourname.radaraddon.world.RiderChunkGate.answered(),
				com.yourname.radaraddon.world.RiderChunkGate.fastPlayers(), com.yourname.radaraddon.world.RiderChunkGate.offThreadNow(), com.yourname.radaraddon.world.RiderChunkGate.offThreadShut(), com.yourname.radaraddon.world.RiderChunkGate.onItsWay());
		src.sendSuccess(() -> Component.literal(head), false);
		src.sendSuccess(() -> Component.literal("[EntityChunkReads] " + com.yourname.radaraddon.world.RiderChunkGate.strictReadStatus()), false);
		src.sendSuccess(() -> Component.literal("[HSE-FLY-1] " + com.yourname.radaraddon.world.ChunkFreeWeapons.report(src.getLevel()) + " " + com.yourname.radaraddon.world.RiderChunkGate.chunkFreeReport()), false);
		if (WORLDS.isEmpty()) src.sendSuccess(() -> Component.literal("[VsAhead] no world has a fast ship"), false);
		String demand = com.yourname.radaraddon.world.ChunkDemand.status(src.getLevel());
		double early = VsAheadConfig.playerViewSpeed();
		src.sendSuccess(() -> Component.literal(String.format(Locale.ROOT, "[VsAhead] new view hold %s | early XZ %s | 3D track %.1f / carrier %.1f m/s | %s",
				VsAheadConfig.noNewChunks() ? "on" : "off", early > 0 ? early + " m/s" : "off",
				0.8 * VsAheadConfig.noNewSpeed(), VsAheadConfig.noNewSpeed(), demand == null ? "nothing held back in this world yet" : demand)), false);
		src.sendSuccess(() -> Component.literal("[VsAhead] " + com.yourname.radaraddon.world.FastPlayerPlace.status() + (VsAheadConfig.coarsePlace() ? "" : " (switched off)")), false);
		src.sendSuccess(() -> Component.literal("[VsAhead] " + com.yourname.radaraddon.world.ChunkSendSpread.status() + (VsAheadConfig.spreadSends() ? "" : " (switched off)")), false);
        if (src.getEntity() instanceof net.minecraft.server.level.ServerPlayer player)
            src.sendSuccess(() -> Component.literal("[CHUNK-R1] " + com.yourname.radaraddon.world.FlightChunkRadius.status(player)), false);
		src.sendSuccess(() -> Component.literal("[VsAhead] " + com.yourname.radaraddon.world.ChunkSendAhead.status() + (VsAheadConfig.sendAhead() ? "" : " (switched off)")), false);
		for (Map.Entry<ResourceKey<Level>, VsAheadWorld> en : WORLDS.entrySet()) {
			VsAheadWorld w = en.getValue();
			String line = String.format(Locale.ROOT, "[VsAhead] %s: %d fast ships; %d columns followed, %d being worked out; asked %d, given %d (%d empty and %d dense sections), taken back %d, taken over by VS %d, failed %d; %.2f ms a column (%d of them block by block, %.1f ms each; the longest %.0f ms)",
					en.getKey().location(), w.fastShips, w.held.size(), w.pending, w.asked, w.given, w.sectionsEmpty, w.sectionsDense, w.removed, w.takenByVs, w.failed, w.jobs == 0 ? 0 : w.jobNanos / 1.0e6 / w.jobs, w.fullJobs, w.fullJobs == 0 ? 0 : w.fullNanos / 1.0e6 / w.fullJobs, w.worstNanos / 1.0e6);
			src.sendSuccess(() -> Component.literal(line + String.format(Locale.ROOT, "; urgent missing lane entries %d (peak %d), terrain give max %.2f ms, ask max %.2f ms",w.urgentMissing,w.urgentPeak,w.giveMaxNs/1e6,w.askMaxNs/1e6) + "; promoted " + w.promoted + ", obsolete jobs cancelled " + w.cancelledQueued + ", vertical coalesces " + w.coalescedLow + ", incomplete retries " + w.incompleteRetry), false);
			src.sendSuccess(() -> Component.literal("[VsAhead] dense sections worker " + w.preparedSections + "; inline " + w.inlineSections + "; reserved " + w.preparation.reservedSections() + "/" + VsAheadPreparation.MAX_SECTIONS + "; worker assembly " + w.prepareTime.status()), false);
			src.sendSuccess(() -> Component.literal("[VsAhead] queue " + w.queueTime.status() + "; ready-to-drain " + w.readyTime.status() + "; noise fill " + w.fillTime.status() + "; classification " + w.classifyTime.status() + "; build batch " + w.buildTime.status() + "; submit batch " + w.submitTime.status()), false);
		}
		return 1;
	}

	/**
	 * The height of the ground at (x, z) as far as it was worked out for a fast ship's physics (the first free y over the
	 * highest block of the column that is not air), where no chunk is loaded to read it from; NaN where nothing is known:
	 * the column is not one a fast ship is about to cross, or all of it within the ship's reach is air (the ground is
	 * further down than the ship can come in the seconds looked ahead). The bare ground of the generator: no trees, no
	 * buildings. For AI pilots: their own ground reading (a loaded chunk's heightmap) has nothing to go by over land a
	 * fast hull asks no chunks for, while the hull's physics has the mountain all the same. Server thread.
	 */
	public static double groundKnown(ServerLevel level, double x, double z) {
		if (level == null || !Double.isFinite(x) || !Double.isFinite(z)) return Double.NaN;
		VsAheadWorld w = WORLDS.get(level.dimension());
		if (w == null || w.retiring) return Double.NaN;
		VsAheadHeld h = w.held.get(ChunkPos.asLong((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4));
		return h == null || h.top == VsAheadHeld.NONE ? Double.NaN : h.top + 1.0;
	}

	/**
	 * Is this ship, right now, one whose physics gets its ground from here and which is too fast for chunks to be made about it
	 * (the config's noNewChunksSpeed, and for two seconds after)? Whoever keeps world chunks about such a ship for the sake of its
	 * physics need not: see {@link com.yourname.radaraddon.world.ChunkDemand#saved}. Server thread.
	 */
	public static boolean carries(ServerLevel level, long shipId) {
		if (level == null || !VsAheadConfig.terrain() || !VsAheadConfig.noNewChunks()) return false;
		VsAheadWorld w = WORLDS.get(level.dimension());
		return w != null && !w.retiring && level.getGameTime() - w.lastTooFast.getOrDefault(shipId, Long.MIN_VALUE / 2) <= 40;
	}

	/** For the bench and the tests: the counters of a world, or null. */
	public static VsAheadWorld peek(ServerLevel level) {
		return WORLDS.get(level.dimension());
	}
}

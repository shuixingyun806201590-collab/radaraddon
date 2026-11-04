package com.radarprobe;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * All probe listeners (FORGE bus, server side only). Every listener only records; none cancels or changes anything.
 * Impact / explosion-start / hurt are heard twice: HIGHEST (before anyone) and LOWEST with receiveCanceled (after
 * everyone), so a line says whether some listener in between cancelled it.
 */
public final class ProbeEvents {
	private static final Map<UUID, ProbeTrack> TRACKS = new HashMap<>();
	/** 1.1.7: removed rounds wait ENDING_TICKS before their end line: Early Warning discards a missile and then starts its
	 *  explosion in the same tick (11-04: closemissile radar_blew=1b, DestructionExplosion on ship 1925, but starts=0 ->
	 *  PASS_NO_BURST / SILENT_END). Explosions / hurts of a round in this window still count. */
	private static final Map<UUID, ProbeTrack> ENDING = new HashMap<>();
	static final int ENDING_TICKS = 2;

	private static ProbeTrack lookup(UUID id) {
		ProbeTrack t = TRACKS.get(id);
		return t != null ? t : ENDING.get(id);
	}
	private static final Map<Object, Boolean> PRE_CANCEL = new java.util.IdentityHashMap<>();
	private static final ArrayDeque<double[]> BURSTS = new ArrayDeque<>(); // x,y,z,tick
	private static final List<long[]> HP_DUE = new ArrayList<>();          // shipId, dueTick, before*1e6, levelIdx
	private static final List<ServerLevel> HP_LEVELS = new ArrayList<>();
	static long tick;

	private ProbeEvents() {}

	static void reset() {
		TRACKS.clear();
		PRE_CANCEL.clear();
		BURSTS.clear();
		HP_DUE.clear();
		HP_LEVELS.clear();
		tick = 0;
	}

	static int tracked() {
		return TRACKS.size();
	}

	// ------------------------------------------------------------------------------------------------ what to track
	static String typeId(Entity e) {
		ResourceLocation k = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
		return k == null ? e.getClass().getName() : k.toString();
	}

	static boolean wanted(Entity e) {
		if (!ProbeConfig.enabled || e == null) return false;
		ResourceLocation k = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
		String ns = k == null ? "" : k.getNamespace();
		boolean projectile = e instanceof Projectile;
		if (ProbeConfig.namespaces.contains(ns)) {
			if (projectile) return true;
			String n = (e.getClass().getSimpleName() + " " + (k == null ? "" : k.getPath())).toLowerCase(Locale.ROOT);
			return n.contains("missile") || n.contains("rocket") || n.contains("bomb") || n.contains("torpedo") || n.contains("shell")
					|| n.contains("projectile") || n.contains("mine") || n.contains("tanshe") || n.contains("warhead") || n.contains("shot");
		}
		return ProbeConfig.allProjectiles && projectile;
	}

	// ------------------------------------------------------------------------------------------------------ life
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void join(EntityJoinLevelEvent event) {
		if (!(event.getLevel() instanceof ServerLevel level) || !wanted(event.getEntity())) return;
		Entity e = event.getEntity();
		String type = typeId(e);
		ProbeTrack t = new ProbeTrack(e, type, tick, event.loadedFromDisk());
		TRACKS.put(e.getUUID(), t);
		Vec3 p = e.position();
		Json j = Json.of(event.loadedFromDisk() ? "rejoin" : "spawn").n("t", tick).s("dim", dim(level)).s("type", type).s("cls", t.cls)
				.n("id", e.getId()).s("uuid", e.getUUID().toString()).xyz("pos", p.x, p.y, p.z)
				.xyz("vel", e.getDeltaMovement().x, e.getDeltaMovement().y, e.getDeltaMovement().z)
				.n("shipAtPos", ProbeReflect.shipAt(level, BlockPos.containing(p)));
		if (e instanceof Projectile pr && pr.getOwner() != null) j.s("owner", typeId(pr.getOwner()));
		ProbeWriter.emit(j);
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void leave(EntityLeaveLevelEvent event) {
		if (!(event.getLevel() instanceof ServerLevel level)) return;
		ProbeTrack t = TRACKS.remove(event.getEntity().getUUID());
		if (t == null) return;
		t.endEntity = event.getEntity();
		t.endWhy = t.endEntity.getRemovalReason();
		t.endLevel = level;
		t.endTick = tick;
		t.endPos = t.endEntity.position();
		ENDING.put(t.uuid, t);
	}

	private static void finish(ProbeTrack t) {
		ServerLevel level = t.endLevel;
		Entity e = t.endEntity;
		Entity.RemovalReason why = t.endWhy;
		Vec3 p = t.endPos;
		t.campaignTransfer = e.getPersistentData().getBoolean("CampaignTransfer");
		t.ciwsHits = Math.max(t.ciwsHits, e.getPersistentData().getInt("radar_ciws_hits"));
		Json j = Json.of("end").n("t", tick).s("dim", dim(level)).s("type", t.type).n("id", t.id).s("uuid", t.uuid.toString())
				.n("age", e.tickCount).n("ticksTracked", tick - t.spawnTick).s("reason", why == null ? "none" : why.name())
				.s("verdict", t.verdict(why)).xyz("pos", p.x, p.y, p.z).xyz("lastVel", t.lastVel.x, t.lastVel.y, t.lastVel.z)
				.d("maxSpeed", t.maxSpeed).d("flown", p.distanceTo(t.spawnPos))
				.n("impacts", t.impacts).n("impactsCancelled", t.impactsCancelled).s("lastImpact", t.lastImpact)
				.n("starts", t.starts).n("startsCancelled", t.startsCancelled).n("detonates", t.detonates).n("blocks", t.blocks)
				.n("hurts", t.hurts).d("hurtTotal", t.hurtTotal).n("ciwsHits", t.ciwsHits).n("terminalTick", t.terminalTick)
				.raw("ships", ships(t)).raw("nbt", nbt(e.getPersistentData()));
		ProbeWriter.emit(j);
		ProbeFuzeWatch.report(t, e, t.verdict(why));
		ProbeFuzeWatch.reportAim(t, e, t.verdict(why));
	}

	@SubscribeEvent
	public static void tick(TickEvent.ServerTickEvent event) {
		if (event.phase != TickEvent.Phase.END) return;
		tick++;
		if (!ENDING.isEmpty()) {
			for (Iterator<ProbeTrack> it = ENDING.values().iterator(); it.hasNext(); ) {
				ProbeTrack t = it.next();
				if (tick - t.endTick < ENDING_TICKS) continue;
				it.remove();
				finish(t);
			}
		}
		ProbeCampaign.tick(tick);
		for (Iterator<ProbeTrack> it = TRACKS.values().iterator(); it.hasNext(); ) {
			ProbeTrack t = it.next();
			Entity e = t.entity;
			if (e.isRemoved()) continue; // the leave event writes its line
			Vec3 v = e.getDeltaMovement();
			t.lastPos = e.position();
			t.lastVel = v;
			t.maxSpeed = Math.max(t.maxSpeed, v.length());
			CompoundTag tag = e.getPersistentData();
			if (t.terminalTick < 0 && tag.getBoolean("radaraddon_destruction_terminal")) {
				t.terminalTick = tick;
				ProbeWriter.emit(Json.of("terminal_flag").n("t", tick).s("type", t.type).n("id", t.id).n("age", e.tickCount)
						.xyz("pos", t.lastPos.x, t.lastPos.y, t.lastPos.z));
			}
			t.ciwsHits = Math.max(t.ciwsHits, tag.getInt("radar_ciws_hits"));
			if (e.level() instanceof ServerLevel sl) ProbeFuzeWatch.sample(sl, t, e);
			long ls = tag.getLong("launch_ship");
			if (ls != t.launchShip) {
				ProbeWriter.emit(Json.of("launch_ship").n("t", tick).s("type", t.type).n("id", t.id).n("age", e.tickCount)
						.n("from", t.launchShip).n("to", ls).bool("late", tag.getBoolean("radaraddon_ctx_late")));
				t.launchShip = ls;
			}
			if (ProbeConfig.trackEvery > 0 && (tick - t.spawnTick) % ProbeConfig.trackEvery == 0) {
				ProbeWriter.emit(Json.of("track").n("t", tick).n("id", t.id).n("age", e.tickCount)
						.xyz("pos", t.lastPos.x, t.lastPos.y, t.lastPos.z).xyz("vel", v.x, v.y, v.z)
						.bool("noPhysics", e.noPhysics).n("target", tag.getLong("target_ship") != 0 ? tag.getLong("target_ship") : tag.getLong("ai_target_ship")));
			}
		}
		while (!BURSTS.isEmpty() && tick - (long) BURSTS.peekFirst()[3] > 40) BURSTS.pollFirst();
		for (Iterator<long[]> it = HP_DUE.iterator(); it.hasNext(); ) {
			long[] d = it.next();
			if (tick < d[1]) continue;
			it.remove();
			ServerLevel level = HP_LEVELS.get((int) d[3]);
			double after = ProbeReflect.taovHp(level, d[0]);
			double debitAfter = ProbeReflect.ewDebit(d[0]);
			ProbeWriter.emit(Json.of("taov_hp").n("t", tick).n("ship", d[0]).d("before", d[2] == Long.MIN_VALUE ? Double.NaN : d[2] / 1e6).d("after", after)
					.d("ewDebitBefore", d[4] == Long.MIN_VALUE ? Double.NaN : d[4] / 1e3).d("ewDebitAfter", debitAfter).d("ewSpan", ProbeReflect.ewSpan(d[0]))
					.n("afterTicks", ProbeConfig.hpAfterTicks).n("taovAi", ProbeReflect.taovAi(d[0])));
		}
	}

	static void endAll(String reason) {
		for (ProbeTrack t : new java.util.ArrayList<>(ENDING.values())) finish(t);
		ENDING.clear();
		for (ProbeTrack t : TRACKS.values()) {
			ProbeWriter.emit(Json.of("end").n("t", tick).s("type", t.type).n("id", t.id).s("uuid", t.uuid.toString())
					.s("reason", reason).s("verdict", "SERVER_STOP").n("impacts", t.impacts).n("starts", t.starts));
		}
		TRACKS.clear();
	}

	// --------------------------------------------------------------------------------------------------- impacts
	@SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
	public static void impactPre(ProjectileImpactEvent event) {
		if (TRACKS.containsKey(event.getProjectile().getUUID())) PRE_CANCEL.put(event, event.isCanceled());
	}

	@SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
	public static void impactPost(ProjectileImpactEvent event) {
		Boolean pre = PRE_CANCEL.remove(event);
		Entity e = event.getProjectile();
		ProbeTrack t = TRACKS.get(e.getUUID());
		if (t == null || !(e.level() instanceof ServerLevel level)) return;
		HitResult hit = event.getRayTraceResult();
		boolean cancelled = event.isCanceled();
		t.impacts++;
		if (cancelled) t.impactsCancelled++;
		Json j = Json.of("impact").n("t", tick).s("type", t.type).n("id", t.id).n("age", e.tickCount)
				.xyz("pos", e.getX(), e.getY(), e.getZ()).bool("cancelled", cancelled)
				.s("cancelledBy", cancelled ? (Boolean.TRUE.equals(pre) ? "before_highest" : "a_listener") : "none");
		long ship = 0L;
		if (hit instanceof BlockHitResult b && hit.getType() == HitResult.Type.BLOCK) {
			BlockPos bp = b.getBlockPos();
			ship = ProbeReflect.shipAt(level, bp);
			j.s("hit", "block").xyz("at", hit.getLocation().x, hit.getLocation().y, hit.getLocation().z)
					.s("block", String.valueOf(BuiltInRegistries.BLOCK.getKey(level.getBlockState(bp).getBlock()))).n("ship", ship);
			t.lastImpact = "block:" + ship;
		} else if (hit instanceof EntityHitResult eh) {
			Entity victim = eh.getEntity();
			ship = ProbeReflect.shipAt(level, victim.blockPosition());
			j.s("hit", "entity").s("victim", typeId(victim)).xyz("at", victim.getX(), victim.getY(), victim.getZ()).n("ship", ship);
			t.lastImpact = "entity:" + typeId(victim);
		} else {
			j.s("hit", hit == null ? "null" : hit.getType().name());
		}
		if (ship > 0L) {
			t.ships.add(ship);
			j.n("taovAi", ProbeReflect.taovAi(ship));
			watchHp(level, ship);
		}
		j.n("launchShip", e.getPersistentData().getLong("launch_ship"));
		ProbeWriter.emit(j);
	}

	// ------------------------------------------------------------------------------------------------- explosions
	@SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
	public static void startPre(ExplosionEvent.Start event) {
		if (event.getLevel().isClientSide()) return;
		PRE_CANCEL.put(event, event.isCanceled());
	}

	@SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
	public static void startPost(ExplosionEvent.Start event) {
		Boolean pre = PRE_CANCEL.remove(event);
		if (!(event.getLevel() instanceof ServerLevel level)) return;
		Explosion ex = event.getExplosion();
		Entity src = exploder(ex);
		ProbeTrack t = src == null ? null : lookup(src.getUUID());
		if (src != null && t == null && !wanted(src)) return; // somebody else's explosion (TNT, creeper...)
		Vec3 at = ex.getPosition();
		boolean cancelled = event.isCanceled();
		if (t != null) {
			t.starts++;
			if (!cancelled) ProbeFuzeWatch.burst(level, t, at, src.tickCount);
			if (cancelled) t.startsCancelled++;
			else if ("DestructionExplosion".equals(ex.getClass().getSimpleName())) t.serviceStarts++;
		}
		Json j = Json.of("explosion_start").n("t", tick).s("dim", dim(level)).s("exploder", src == null ? "none" : typeId(src))
				.n("id", src == null ? -1 : src.getId()).s("explosion", ex.getClass().getSimpleName())
				.xyz("at", at.x, at.y, at.z).bool("cancelled", cancelled)
				.s("cancelledBy", cancelled ? (Boolean.TRUE.equals(pre) ? "before_highest" : "a_listener") : "none")
				.n("shipAtCenter", ProbeReflect.shipAt(level, BlockPos.containing(at)));
		if (src != null) j.n("age", src.tickCount).n("launchShip", src.getPersistentData().getLong("launch_ship"));
		if (!cancelled) {
			BURSTS.addLast(new double[] {at.x, at.y, at.z, tick});
			j.raw("shipsNear", near(level, at, t));
		}
		ProbeWriter.emit(j);
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void detonate(ExplosionEvent.Detonate event) {
		if (!(event.getLevel() instanceof ServerLevel level)) return;
		Explosion ex = event.getExplosion();
		Entity src = exploder(ex);
		ProbeTrack t = src == null ? null : lookup(src.getUUID());
		if (src != null && t == null && !wanted(src)) return;
		int blocks = event.getAffectedBlocks().size();
		int ents = event.getAffectedEntities().size();
		if (t != null) {
			t.detonates++;
			t.blocks += blocks;
		}
		Vec3 at = ex.getPosition();
		ProbeWriter.emit(Json.of("detonate").n("t", tick).s("exploder", src == null ? "none" : typeId(src)).n("id", src == null ? -1 : src.getId())
				.s("explosion", ex.getClass().getSimpleName()).xyz("at", at.x, at.y, at.z).n("blocks", blocks).n("entities", ents));
	}

	// ------------------------------------------------------------------------------------------------------ hurt
	@SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
	public static void hurtPre(LivingHurtEvent event) {
		if (relevant(event.getEntity(), event.getSource())) PRE_CANCEL.put(event, event.isCanceled());
	}

	@SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
	public static void hurtPost(LivingHurtEvent event) {
		Boolean pre = PRE_CANCEL.remove(event);
		if (pre == null) return;
		DamageSource s = event.getSource();
		Entity direct = s.getDirectEntity();
		ProbeTrack t = direct == null ? null : lookup(direct.getUUID());
		if (t != null && !event.isCanceled()) {
			t.hurts++;
			t.hurtTotal += event.getAmount();
		}
		Entity v = event.getEntity();
		ProbeWriter.emit(Json.of("hurt").n("t", tick).s("victim", typeId(v)).s("damage", s.getMsgId()).s("direct", direct == null ? "none" : typeId(direct))
				.n("id", direct == null ? -1 : direct.getId()).d("amount", event.getAmount()).bool("cancelled", event.isCanceled())
				.s("cancelledBy", event.isCanceled() ? (pre ? "before_highest" : "a_listener") : "none").xyz("at", v.getX(), v.getY(), v.getZ()));
	}

	@SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
	public static void damage(LivingDamageEvent event) {
		if (!relevant(event.getEntity(), event.getSource())) return;
		ProbeWriter.emit(Json.of("damage_final").n("t", tick).s("victim", typeId(event.getEntity())).s("damage", event.getSource().getMsgId())
				.d("amount", event.getAmount()).bool("cancelled", event.isCanceled()).d("hpAfter", event.getEntity().getHealth() - event.getAmount()));
	}

	private static boolean relevant(Entity victim, DamageSource s) {
		if (victim == null || victim.level().isClientSide()) return false;
		Entity direct = s.getDirectEntity();
		if (direct != null && TRACKS.containsKey(direct.getUUID())) return true;
		if (!s.is(DamageTypeTags.IS_EXPLOSION)) return false;
		double r2 = ProbeConfig.nearRadius * ProbeConfig.nearRadius;
		for (double[] b : BURSTS) {
			if (tick - (long) b[3] <= 5 && victim.distanceToSqr(b[0], b[1], b[2]) <= r2) return true;
		}
		return false;
	}

	// --------------------------------------------------------------------------------------------------- helpers
	static Entity exploder(Explosion ex) {
		try {
			Entity e = ex.getExploder();
			return e != null ? e : ex.getIndirectSourceEntity();
		} catch (Throwable t) {
			return null;
		}
	}

	private static String near(ServerLevel level, Vec3 at, ProbeTrack t) {
		double r = ProbeConfig.nearRadius;
		long[] ids = ProbeReflect.shipsIntersecting(level, new AABB(at, at).inflate(r), 8);
		StringBuilder b = new StringBuilder("[");
		for (int i = 0; i < ids.length; i++) {
			if (i > 0) b.append(',');
			int ai = ProbeReflect.taovAi(ids[i]);
			double hp = ProbeReflect.taovHp(level, ids[i]);
			b.append("{\"ship\":").append(ids[i]).append(",\"taovAi\":").append(ai)
					.append(",\"hp\":").append(Double.isFinite(hp) ? String.format(Locale.ROOT, "%.4f", hp) : "null").append('}');
			if (t != null) t.ships.add(ids[i]);
			if (ai == 1 || Double.isFinite(hp)) watchHp(level, ids[i]);
		}
		return b.append(']').toString();
	}

	private static void watchHp(ServerLevel level, long ship) {
		if (ProbeConfig.hpAfterTicks <= 0 || HP_DUE.size() > 512) return;
		for (long[] d : HP_DUE) if (d[0] == ship && d[1] > tick) return; // one pending sample per ship
		double before = ProbeReflect.taovHp(level, ship);
		if (!Double.isFinite(before) && ProbeReflect.taovAi(ship) != 1) return;
		int li = HP_LEVELS.indexOf(level);
		if (li < 0) {
			HP_LEVELS.add(level);
			li = HP_LEVELS.size() - 1;
		}
		double debit = ProbeReflect.ewDebit(ship);
		HP_DUE.add(new long[] {ship, tick + ProbeConfig.hpAfterTicks, Double.isFinite(before) ? Math.round(before * 1e6) : Long.MIN_VALUE, li,
				Double.isFinite(debit) ? Math.round(debit * 1e3) : Long.MIN_VALUE});
	}

	private static String ships(ProbeTrack t) {
		StringBuilder b = new StringBuilder("[");
		int i = 0;
		for (long id : t.ships) {
			if (i++ > 0) b.append(',');
			b.append(id);
		}
		return b.append(']').toString();
	}

	/** Early Warning's state keys on the round (terminal / start / living / launch ship / targets / dud ...). */
	static String nbt(CompoundTag tag) {
		StringBuilder b = new StringBuilder("{");
		int n = 0;
		for (String k : tag.getAllKeys()) {
			String low = k.toLowerCase(Locale.ROOT);
			if (!(low.startsWith("radaraddon") || low.startsWith("radar_") || low.contains("launch") || low.contains("target")
					|| low.contains("fuse") || low.contains("dud") || low.contains("arm"))) continue;
			Tag v = tag.get(k);
			if (!(v instanceof NumericTag) && !(v instanceof StringTag)) continue;
			if (n++ >= 40) break;
			if (n > 1) b.append(',');
			b.append(Json.quote(k)).append(':').append(Json.quote(v.getAsString()));
		}
		return b.append('}').toString();
	}

	static String dim(ServerLevel level) {
		return level.dimension().location().toString();
	}
}

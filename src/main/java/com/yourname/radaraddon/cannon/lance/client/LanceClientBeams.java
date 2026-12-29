package com.yourname.radaraddon.cannon.lance.client;

import com.yourname.radaraddon.cannon.lance.LimbLance;
import com.yourname.radaraddon.cannon.lance.LanceLayout;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.cannon.lance.LanceAnimMath;
import com.yourname.radaraddon.cannon.lance.LanceAnimPose;
import com.yourname.radaraddon.cannon.lance.LanceBeamPacket;
import com.yourname.radaraddon.cannon.lance.LanceBlockEntity;
import com.yourname.radaraddon.cannon.lance.LanceSmokeMath;
import com.yourname.radaraddon.cannon.lance.LancePhase;
import com.yourname.radaraddon.cannon.lance.LanceRayMath;
import com.yourname.radaraddon.cannon.lance.LanceRegistry;
import com.yourname.radaraddon.cannon.lance.LanceStage;
import com.yourname.radaraddon.client.beam.BeamColumnRenderer;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * LANCE-1 客户端：收包 → 远距光柱（自有 buffer，加色，不依赖实体追踪/目标区块）、音画时序、命中特效、散热白烟。
 * <ul>
 * <li>声：时序全在 LanceSoundPlan/LanceSoundCue：充能 3.5 s → fire_start 一次（4.29 s）→ 86 tick 后接 fire_loop 3.573 s 循环（挂炮口）→ 停火 stop（截断起音/循环），热量 ≥0.5 再加散热片排气 vent；命中声循环挂命中点；过载每秒一声；冷却完 ready。</li>
 * <li>白烟：面包 whitetrailsmoke_1 原帧（radaraddon 命名空间里的那套），节奏见 LanceSmokeMath（美术 thermal_fx.json）；
 *     预算：每门同时 ≤40 片、全局 ≤96 片，粒子设置“最少”时不出。</li>
 * <li>LANCE-2：BER（LanceModuleRenderer）经 {@link #poseFor} 取动画姿态；收包时把炮体里的光矛 BE 绑到实体 id。</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class LanceClientBeams {
    private static final Map<Integer, LanceClientLance> LANCES = new HashMap<>();
    private static final RandomSource RNG = RandomSource.create();
    private static final int SMOKE_LIFE = LanceSmokeMath.LIFE_TICKS;      // 2.3 s，同美术
    private static final int SMOKE_PER_LANCE = LanceSmokeMath.PER_LANCE;
    private static final int SMOKE_GLOBAL = LanceSmokeMath.GLOBAL;
    /** 我们生成的烟片：每 tick 重设速度（补面包烟片重力），世界 +Y 匀速上浮。 */
    private static final List<Object[]> RIDES = new ArrayList<>();
    private static final LanceAnimPose REST = new LanceAnimPose();
    private static final int EXPIRE_TICKS = 40;
    private static final Map<Integer, int[]> SMOKE_RING = new HashMap<>();
    private static int globalSmoke;
    private static final int[] GLOBAL_RING = new int[SMOKE_LIFE];
    private static long clientTick;

    private LanceClientBeams() {}

    // ------------------------------------------------------------------ packets

    static void accept(LanceBeamPacket m) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        LanceClientLance l = LANCES.computeIfAbsent(m.id, LanceClientLance::new);
        LancePhase before = l.phase;
        LanceStage stageBefore = l.stage;
        Vec3 from = new Vec3(m.fx, m.fy, m.fz);
        Vec3 to = new Vec3(m.tx, m.ty, m.tz);
        boolean fresh = l.from == null || l.from.distanceToSqr(from) > 64.0;
        l.prevFrom = fresh ? from : l.lerpFrom(progress(l, 0f));
        l.prevTo = fresh || !before.beam() ? to : l.lerpTo(progress(l, 0f));
        l.from = from;
        l.to = to;
        l.packetTo = to;
        l.dir(); // 记住炮轴，冷却包里排烟位置用
        l.phase = m.phase();
        l.stage = m.stage();
        l.heat = m.heat01();
        l.charge = m.charge01();
        l.hit = (m.flags & LanceBeamPacket.FLAG_HIT) != 0;
        l.radiators = Math.max(1, m.radiators);
        l.guides = m.guides;
        l.updateTick = clientTick;
        l.shipId = m.onShip() ? m.muzzle.shipId : 0L;
        if (l.shipId != 0) {
            l.muzzleAnchor = m.muzzle;
            l.boreAnchor = m.bore;
            l.freeLen = m.freeLen;
            if (followShip(mc.level, l)) { // 船上：起点不插值服务器的晚到世界点，直接用本机渲染变换
                l.prevFrom = l.from;
                l.prevTo = l.to;
            }
        }
        if (clientTick >= l.bindAt) {
            bind(mc.level, m.id);
            l.bindAt = clientTick + 20;
        }
        transitions(mc.level, l, before, stageBefore);
        if (l.phase == LancePhase.IDLE || l.phase == LancePhase.DESTROYED) {
            l.stopSounds();
            LANCES.remove(l.id);
            SMOKE_RING.remove(l.id);
        }
    }

    /** 船上光矛：用这艘船当前的渲染变换算 {from,to,dir}；不在船上/船没加载返回 null。 */
    private static double[] limbEndpoints(ClientLevel level,LanceClientLance l,float partial) {
        if (!(level.getEntity(l.id) instanceof CranePartEntity part)) return null;
        if (!part.getUUID().equals(l.limbId)) {
            var layout=LimbLance.scan(part);
            if (layout==null) return null;
            l.limbId=part.getUUID();
            l.limbExit=layout.positions.get(layout.layout.muzzleIndex).getCenter().add(
                    Vec3.atLowerCornerOf(layout.orientation.getNormal()).scale(LanceLayout.MUZZLE_EXIT_FROM_CENTER));
            l.limbBack=layout.positions.get(0).getCenter();
        }
        var ship=VsPhysics.shipAt(level,part.owner()==null?part.blockPosition():part.owner());
        if (ship==null) return null;
        Vec3 a=VsPhysics.pointToWorld(ship,part.renderPoint(l.limbExit,partial),true);
        Vec3 back=VsPhysics.pointToWorld(ship,part.renderPoint(l.limbBack,partial),true);
        if (a==null || back==null) return null;
        Vec3 axis=a.subtract(back).normalize();
        Vec3 segment=l.packetTo.subtract(l.from);
        double length=segment.length();
        // Drop stale frames rather than drawing a diagonal link to an old endpoint.
        if (length>.05 && axis.dot(segment)<length*.99) length=0;
        Vec3 end=a.add(axis.scale(length));
        return new double[]{a.x,a.y,a.z,end.x,end.y,end.z,axis.x,axis.y,axis.z};
    }

    static double[] shipEndpoints(ClientLevel level, LanceClientLance l) {
        if (l.shipId == 0 || l.muzzleAnchor == null || level == null) return null;
        // TK-015：船锚点按该船本帧渲染变换解析；船不在本机就返回 null，走世界坐标插值。
        com.yourname.radaraddon.vs2.ShipPointTransform tf = com.yourname.radaraddon.vs2.ShipAnchor.renderTransform(level, l.shipId);
        if (tf == null) return null;
        return com.yourname.radaraddon.cannon.lance.LanceShipBeam.endpoints(tf, l.muzzleAnchor, l.boreAnchor,
                l.hit && l.phase.beam(), new double[]{l.packetTo.x, l.packetTo.y, l.packetTo.z}, l.freeLen);
    }

    /** 把 l.from/l.to/炮轴换成船当前位置（声音跟随、排烟口、命中特效用）。 */
    private static boolean followShip(ClientLevel level, LanceClientLance l) {
        double[] e = shipEndpoints(level, l);
        if (e == null) return false;
        l.from = new Vec3(e[0], e[1], e[2]);
        l.to = l.phase.beam() ? new Vec3(e[3], e[4], e[5]) : l.from;
        l.axis = new Vec3(e[6], e[7], e[8]);
        return true;
    }

    private static void transitions(ClientLevel level, LanceClientLance l, LancePhase before, LanceStage stageBefore) {
        LancePhase now = l.phase;
        if (now == before) {
            syncImpactLoop(l);
            return;
        }
        if (now == LancePhase.CHARGING) l.chargeTick = clientTick;
        if (now.beam() && !before.beam()) l.fireTick = clientTick;
        if (now == LancePhase.OVERLOAD && before != LancePhase.OVERLOAD) l.overloadSince = clientTick;
        if (!now.beam() && before.beam()) {
            l.stopSounds();
            l.stopTick = clientTick;
        }
        for (com.yourname.radaraddon.cannon.lance.LanceSoundCue cue
                : com.yourname.radaraddon.cannon.lance.LanceSoundPlan.onTransition(before, now, l.heat)) {
            cue(level, l, cue);
        }
        syncImpactLoop(l);
    }

    /** 按 LanceSoundPlan 放一个声音：循环/起音用跟随声（停火即截断），其余一次性；位置按声源（炮口/命中点/散热片）。 */
    private static void cue(ClientLevel level, LanceClientLance l, com.yourname.radaraddon.cannon.lance.LanceSoundCue cue) {
        SoundEvent ev = event(cue);
        switch (cue) {
            case FIRE_START -> {
                l.fireStart = new LanceLoopSound(ev, 1.5f, 1.0f, pt -> alive(l) && l.phase.beam() ? soundPoint(l, (float)pt, false) : null, false);
                Minecraft.getInstance().getSoundManager().play(l.fireStart);
            }
            case FIRE_LOOP -> {
                l.fireLoop = new LanceLoopSound(ev, 1.5f, 1.0f, pt -> alive(l) && l.phase.beam() ? soundPoint(l, (float)pt, false) : null);
                Minecraft.getInstance().getSoundManager().playDelayed(l.fireLoop, cue.delayTicks);
            }
            default -> {
                if (cue.delayTicks > 0) {
                    l.pending.add(new long[]{clientTick + cue.delayTicks, cue.ordinal()});
                } else {
                    play(level, where(l, cue.emitter), ev, 1.5f, 1.0f);
                }
            }
        }
    }

    static SoundEvent event(com.yourname.radaraddon.cannon.lance.LanceSoundCue cue) {
        return switch (cue) {
            case CHARGE -> LanceRegistry.SND_CHARGE.get();
            case FIRE_START -> LanceRegistry.SND_FIRE_START.get();
            case FIRE_LOOP -> LanceRegistry.SND_FIRE_LOOP.get();
            case IMPACT_LOOP -> LanceRegistry.SND_IMPACT.get();
            case STOP -> LanceRegistry.SND_STOP.get();
            case VENT -> LanceRegistry.SND_VENT.get();
            case READY -> LanceRegistry.SND_READY.get();
            case OVERLOAD -> LanceRegistry.SND_OVERLOAD.get();
        };
    }

    private static Vec3 where(LanceClientLance l, com.yourname.radaraddon.cannon.lance.LanceSoundEmitter e) {
        return switch (e) {
            case HIT -> l.to;
            case RADIATOR -> l.from == null ? null : exhaust(l, 0, true);
            default -> l.from;
        };
    }

    /** 已组装炮体里的光矛 BE 认领所属实体 id（BER 按它取动画状态）；Create 客户端 contraption 的 BE 都在 presentBlockEntities。 */
    private static void bind(ClientLevel level, int id) {
        Entity e = level.getEntity(id);
        if (!(e instanceof com.simibubi.create.content.contraptions.AbstractContraptionEntity ace) || ace.getContraption() == null) return;
        for (BlockEntity be : ace.getContraption().presentBlockEntities.values()) {
            if (be instanceof LanceBlockEntity lbe) lbe.clientLanceId = id;
        }
    }

    /**
     * 光束当前颜色 {外壳, 内芯}：按客户端记的出束时刻估计已出束 tick，交给 LanceBeamColor 渐变；
     * 估计值被夹在服务器同步的阶段窗口内，所以颜色永远不会跑到和伤害档不符的颜色。
     */
    static int[] beamColors(LanceClientLance l, float partial) {
        if (!l.phase.beam() || l.stage == LanceStage.NONE) return new int[]{LanceStage.RED.shell, LanceStage.RED.core};
        double fired = l.fireTick < 0 ? 0 : clientTick + partial - l.fireTick;
        return com.yourname.radaraddon.cannon.lance.LanceBeamColor.colors(fired, l.stage.index, l.radiators);
    }

    /** LanceModuleRenderer 每帧取姿态；无状态（未组装/空闲）= 静止姿态。 */
    static LanceAnimPose poseFor(int id, float partial) {
        LanceClientLance l = id < 0 ? null : LANCES.get(id);
        if (l == null) return REST;
        double now = clientTick + partial;
        double sinceFire = l.fireTick < 0 ? 0 : (now - l.fireTick) / 20.0;
        double sinceStop = l.stopTick < 0 ? 0 : (now - l.stopTick) / 20.0;
        double charge = l.phase == LancePhase.CHARGING
                ? Math.min(1.0, l.charge + (now - l.updateTick) / com.yourname.radaraddon.cannon.lance.LanceTuning.CHARGE_TICKS)
                : l.charge;
        LanceAnimPose p = LanceAnimMath.pose(l.phase, charge, sinceFire, sinceStop, l.heatShown);
        p.tint = l.stage == LanceStage.NONE ? LanceStage.RED.shell : beamColors(l, partial)[0];
        return p;
    }

    private static Vec3 soundPoint(LanceClientLance l, float partial, boolean impact) {
        var level = Minecraft.getInstance().level;
        if (level == null) return null;
        double[] endpoints = limbEndpoints(level, l, partial);
        if (endpoints == null) endpoints = shipEndpoints(level, l);
        int i = impact ? 3 : 0;
        if (endpoints != null) return new Vec3(endpoints[i], endpoints[i+1], endpoints[i+2]);
        double t = progress(l, partial);
        return impact ? l.lerpTo(t) : l.lerpFrom(t);
    }

    private static void syncImpactLoop(LanceClientLance l) {
        boolean want = com.yourname.radaraddon.cannon.lance.LanceSoundPlan.impactLoop(l.phase, l.hit);
        if (want && l.impactLoop == null) {
            l.impactLoop = new LanceLoopSound(LanceRegistry.SND_IMPACT.get(), 1.5f, 1.0f,
                    pt -> alive(l) && l.phase.beam() && l.hit ? soundPoint(l, (float)pt, true) : null);
            Minecraft.getInstance().getSoundManager().play(l.impactLoop);
        } else if (!want && l.impactLoop != null) {
            l.impactLoop.finish();
            l.impactLoop = null;
        }
    }

    private static boolean alive(LanceClientLance l) {
        return LANCES.get(l.id) == l;
    }

    private static void play(ClientLevel level, Vec3 p, SoundEvent ev, float vol, float pitch) {
        if (p == null) return;
        level.playLocalSound(p.x, p.y, p.z, ev, SoundSource.BLOCKS, vol, pitch, false);
    }

    private static double progress(LanceClientLance l, float partial) {
        return Math.max(0.0, Math.min(1.0, (clientTick + partial - l.updateTick) / 2.0));
    }

    // ------------------------------------------------------------------ tick: expiry, smoke, impact fx

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            if (!LANCES.isEmpty()) clear();
            return;
        }
        if (mc.isPaused()) return;
        clientTick++;
        int slot = (int) (clientTick % SMOKE_LIFE);
        globalSmoke -= GLOBAL_RING[slot];
        GLOBAL_RING[slot] = 0;
        boolean particles = mc.options.particles().get() != ParticleStatus.MINIMAL;
        Iterator<LanceClientLance> it = LANCES.values().iterator();
        while (it.hasNext()) {
            LanceClientLance l = it.next();
            followShip(level, l); // 船上：声源/烟/命中特效的锚点每 tick 跟船
            int[] ring = SMOKE_RING.computeIfAbsent(l.id, k -> new int[SMOKE_LIFE + 1]);
            ring[SMOKE_LIFE] -= ring[slot];
            ring[slot] = 0;
            if (clientTick - l.updateTick > EXPIRE_TICKS) {
                l.stopSounds();
                it.remove();
                SMOKE_RING.remove(l.id);
                continue;
            }
            if (com.yourname.radaraddon.cannon.lance.LanceSoundPlan.overloadBeep(l.phase, clientTick - l.overloadSince)) {
                play(level, l.from, LanceRegistry.SND_OVERLOAD.get(), 1.5f, 1.0f);
            }
            for (Iterator<long[]> pi = l.pending.iterator(); pi.hasNext(); ) {
                long[] p = pi.next();
                if (clientTick < p[0]) continue;
                pi.remove();
                com.yourname.radaraddon.cannon.lance.LanceSoundCue c = com.yourname.radaraddon.cannon.lance.LanceSoundCue.values()[(int) p[1]];
                play(level, where(l, c.emitter), event(c), 1.5f, 1.0f);
            }
            l.heatShown += (l.heat - l.heatShown) * 0.25;
            if (!particles || l.from == null) continue;
            if (l.phase.beam() && l.hit) impactFx(level, l);
            long inPhase = l.phase.beam() ? clientTick - l.fireTick : clientTick - l.stopTick;
            for (int i = 0; i < l.radiators && i < LanceSmokeMath.MAX_MODULES; i++) {
                if (LanceSmokeMath.emits(l.phase, l.heat, inPhase, i)) {
                    spawnSmoke(level, l, exhaust(l, i, LanceSmokeMath.leftVent(l.smokeSerial++)), (float) LanceSmokeMath.NORMAL_SCALE);
                }
            }
            if (l.stopTick >= 0 && LanceSmokeMath.burst(l.phase, clientTick - l.stopTick)) smokeBurst(level, l);
        }
        ride();
    }

    /** 让我们的烟片匀速上浮（面包烟片自带重力会下坠）。 */
    private static void ride() {
        Iterator<Object[]> it = RIDES.iterator();
        while (it.hasNext()) {
            Object[] r = it.next();
            Particle p = (Particle) r[0];
            if (!p.isAlive()) {
                it.remove();
                continue;
            }
            double[] v = (double[]) r[1];
            p.setParticleSpeed(v[0], v[1] + LanceSmokeMath.GRAVITY_COMP, v[2]);
        }
    }

    /** 第 i 节散热（默认散热节在直管前）的顶部排气口；alt 交替两侧。 */
    private static Vec3 exhaust(LanceClientLance l, int i, boolean alt) {
        Vec3 dir = l.dir();
        if (dir == null) {
            // 非开火包里 to = from，方向用不上：烟从炮口附近冒
            return l.from.add(0, 0.6, 0);
        }
        double back = 0.55 + l.radiators + l.guides - i;
        double[] up = LanceRayMath.upOf(dir.x, dir.y, dir.z);
        Vec3 u = new Vec3(up[0], up[1], up[2]);
        Vec3 side = dir.cross(u).normalize().scale(alt ? 0.22 : -0.22);
        return l.from.subtract(dir.scale(back)).add(u.scale(0.55)).add(side);
    }

    private static void smokeBurst(ClientLevel level, LanceClientLance l) {
        for (int i = 0; i < l.radiators && i < LanceSmokeMath.MAX_MODULES; i++) {
            for (int k = 0; k < 2; k++) {
                spawnSmoke(level, l, exhaust(l, i, k == 0), (float) LanceSmokeMath.BURST_SCALE);
            }
        }
    }

    private static void spawnSmoke(ClientLevel level, LanceClientLance l, Vec3 p, float scale) {
        int[] ring = SMOKE_RING.computeIfAbsent(l.id, k -> new int[SMOKE_LIFE + 1]);
        if (ring[SMOKE_LIFE] >= SMOKE_PER_LANCE || globalSmoke >= SMOKE_GLOBAL) return;
        Particle pt = Minecraft.getInstance().particleEngine.createParticle(
                MianbaosModernwarfareModParticleTypes.WHITETRAILSMOKE_1.get(), p.x, p.y, p.z,
                0, 0, 0);
        if (pt == null) return;
        pt.setLifetime(SMOKE_LIFE);
        pt.scale(scale);
        double[] v = {(RNG.nextDouble() - 0.5) * 0.01, LanceSmokeMath.rise(RNG.nextDouble()), (RNG.nextDouble() - 0.5) * 0.01};
        pt.setParticleSpeed(v[0], v[1], v[2]);
        RIDES.add(new Object[]{pt, v});
        int slot = (int) (clientTick % SMOKE_LIFE);
        ring[slot]++;
        ring[SMOKE_LIFE]++;
        GLOBAL_RING[slot]++;
        globalSmoke++;
    }

    private static void impactFx(ClientLevel level, LanceClientLance l) {
        Vec3 p = l.to;
        int n = l.stage == LanceStage.BLUE ? 3 : l.stage == LanceStage.WHITE ? 2 : 1;
        for (int i = 0; i < n; i++) {
            ParticleOptions t = switch (l.stage) {
                case RED -> RNG.nextBoolean() ? ParticleTypes.SMOKE : ParticleTypes.FLAME;
                case YELLOW -> RNG.nextBoolean() ? ParticleTypes.LAVA : ParticleTypes.FLAME;
                case WHITE -> RNG.nextBoolean() ? ParticleTypes.LAVA : ParticleTypes.END_ROD;
                default -> RNG.nextBoolean() ? ParticleTypes.END_ROD : ParticleTypes.ELECTRIC_SPARK;
            };
            level.addParticle(t, p.x + (RNG.nextDouble() - 0.5) * 0.6, p.y + (RNG.nextDouble() - 0.5) * 0.6,
                    p.z + (RNG.nextDouble() - 0.5) * 0.6, (RNG.nextDouble() - 0.5) * 0.15, RNG.nextDouble() * 0.12,
                    (RNG.nextDouble() - 0.5) * 0.15);
        }
        if (clientTick % 4 == 0) level.addParticle(ParticleTypes.LARGE_SMOKE, p.x, p.y + 0.3, p.z, 0, 0.05, 0);
    }

    // ------------------------------------------------------------------ render

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || LANCES.isEmpty()) return;
        if (ShaderPipelineCompat.shadowPass()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(mc.level)) return;
        Vec3 cam = event.getCamera().getPosition();
        float partial = event.getPartialTick();
        PoseStack pose = event.getPoseStack();
        BeamColumnRenderer.beginAdditive();
        BufferBuilder buf = BeamColumnRenderer.begin();
        try {
            for (LanceClientLance l : LANCES.values()) {
                if (l.from == null) continue;
                double t = progress(l, partial);
                // 船上：本帧用该船渲染变换（本帧 partialTick）算炮口/远端；拿不到船再退回世界坐标插值。
                double[] sp = limbEndpoints(mc.level,l,partial);
                if (sp==null && l.limbId!=null) continue;
                if (sp==null) sp=shipEndpoints(mc.level,l);
                Vec3 a = (sp != null ? new Vec3(sp[0], sp[1], sp[2]) : l.lerpFrom(t)).subtract(cam);
                if (l.phase == LancePhase.CHARGING) {
                    chargeGlow(buf, pose, l, a);
                    continue;
                }
                if (!l.phase.beam()) continue;
                Vec3 b = (sp != null ? new Vec3(sp[3], sp[4], sp[5]) : l.lerpTo(t)).subtract(cam);
                Vec3 d = b.subtract(a);
                double len = d.length();
                if (len < 0.05) continue;
                Vec3 dir = d.scale(1.0 / len);
                double[] u = LanceRayMath.upOf(dir.x, dir.y, dir.z);
                Vec3 up = new Vec3(u[0], u[1], u[2]);
                float flicker = 0.88f + 0.12f * (float) Math.sin((clientTick + partial) * 1.7 + l.id);
                double shell = 0.30;
                if (l.stage == LanceStage.BLUE) {
                    shell = 0.30 + 0.03 * Math.sin((clientTick + partial) * 0.9); // 峰值 0.66 宽
                }
                int[] col = beamColors(l, partial); // 颜色渐变（伤害档仍按服务器的 stage 跳）
                BeamColumnRenderer.column(buf, pose, a, b, up, 0.11, shell, 0.62, 0.0022,
                        col[1], col[0], flicker);
                if (l.hit) {
                    double fl = 0.45 + 0.1 * flicker;
                    BeamColumnRenderer.prism(buf, pose, b.subtract(dir.scale(fl)), b.add(dir.scale(0.1)), up, fl,
                            BeamColumnRenderer.red(col[1]), BeamColumnRenderer.green(col[1]),
                            BeamColumnRenderer.blue(col[1]), 0.35f);
                }
            }
            BeamColumnRenderer.draw();
        } finally {
            BeamColumnRenderer.discard();
            BeamColumnRenderer.endAdditive();
        }
    }

    private static void chargeGlow(BufferBuilder buf, PoseStack pose, LanceClientLance l, Vec3 a) {
        double c = l.charge;
        if (c <= 0.02) return;
        double half = 0.06 + 0.22 * c;
        Vec3 up = new Vec3(0, 1, 0);
        Vec3 side = new Vec3(1, 0, 0);
        float alpha = (float) (0.25 + 0.5 * c);
        BeamColumnRenderer.prism(buf, pose, a.subtract(side.scale(half)), a.add(side.scale(half)), up, half,
                1.0f, 0.35f + 0.4f * (float) c, 0.2f + 0.6f * (float) c, alpha);
    }

    @SubscribeEvent
    public static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }

    private static void clear() {
        for (LanceClientLance l : LANCES.values()) l.stopSounds();
        LANCES.clear();
        SMOKE_RING.clear();
        RIDES.clear();
        java.util.Arrays.fill(GLOBAL_RING, 0);
        globalSmoke = 0;
    }
}

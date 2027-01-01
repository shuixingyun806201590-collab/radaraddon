package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.ActiveMissileSnap;
import com.yourname.radaraddon.MissileChaseChunkSupport;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.aps.AiCiwsTargeting;
import com.yourname.radaraddon.aps.ApsInterceptorGuidance;
import com.yourname.radaraddon.aps.CiwsVsTargeting;
import com.yourname.radaraddon.block.AiCiwsBlock;
import com.yourname.radaraddon.bread.BombFallAudio;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * AI 近防炮：无 GUI / FE / 弹药。累计开火 20s 后冷却 200s。打玩家飞机和玩家导弹。
 */
public class AiCiwsBlockEntity extends BlockEntity implements CiwsTurretAnim, com.yourname.radaraddon.thermal.ThermalEmitter {

    public static final String NBT_HITS = CiwsBlockEntity.NBT_HITS;
    public static final int FIRE_BUDGET = 400;
    public static final int COOL_TICKS = 4000;

    private static final float MUZZLE = 6.0f;
    private static final float SLEW_YAW = 8f;
    private static final float SLEW_PITCH = 6f;
    private static final int REST_HOLD_TICKS = 12;
    private static final float PITCH_MIN = -85f;
    private static final float PITCH_MAX = 35f;
    private static final int FIRE_START_HOLD = 66;
    private static final int FIRE_LOOP_PERIOD = 70;

    private float yawDeg;
    private float pitchDeg;
    private boolean firing;
    private UUID assigned;
    private long assignedShipId;
    private int fireAge;
    private int fireSfxCool;
    private int syncCooldown;
    private int restHold;
    private float lastSentYaw;
    private float lastSentPitch;
    private UUID losUuid;
    private long losShipId;
    private long losUntil;
    private boolean losLast;
    private int fireUsed;
    private int coolLeft;
    /** 战役节点近防炮（CampaignCiws）：只打 300 格内 VS 船/载具和玩家，不打导弹/飞机；每秒重查一次。 */
    private boolean campaign;
    private int campaignCheck;

    private float renderYaw = Float.NaN;
    private float prevRenderYaw;
    private float renderPitch;
    private float prevRenderPitch;
    private float clientFireAge;
    private boolean lastFiring;
    public long lastClientTracerGameTime = Long.MIN_VALUE;

    public AiCiwsBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.AI_CIWS_ENTITY.get(), pos, state);
        this.yawDeg = restYaw(state);
        this.lastSentYaw = this.yawDeg;
    }

    @Override
    public float yawRad(float partial) {
        return Mth.DEG_TO_RAD * Mth.rotLerp(partial, prevRenderYaw, renderYaw);
    }

    @Override
    public float pitchRad(float partial) {
        return Mth.DEG_TO_RAD * Mth.lerp(partial, prevRenderPitch, renderPitch);
    }

    /** Thermal (10-21): BER-only model; a firing gun barrel glows. */
    @Override public int thermalHeat() { return firing ? 236 : 168; }
    @Override public void onLoad() { super.onLoad(); com.yourname.radaraddon.thermal.ThermalEmitters.loaded(this); }
    @Override public void setRemoved() { com.yourname.radaraddon.thermal.ThermalEmitters.removed(this); super.setRemoved(); }
    @Override public void onChunkUnloaded() { com.yourname.radaraddon.thermal.ThermalEmitters.removed(this); super.onChunkUnloaded(); }

    @Override
    public boolean firing() {
        return firing;
    }

    @Override
    public float fireAge(float partial) {
        return clientFireAge + (firing ? partial : 0f);
    }

    @Override
    public long clientTracerGameTime() {
        return lastClientTracerGameTime;
    }

    @Override
    public void setClientTracerGameTime(long t) {
        lastClientTracerGameTime = t;
    }

    /** Client only: fake rounds of the renderer, and the synced distance to the current target (0 = none). */
    private com.yourname.radaraddon.aps.CiwsTracerBurst clientTracers;
    private float clientTargetDist;
    /** Server: distance to what the gun is on this tick (for the client rounds' end point). */
    private float targetDist;

    @Override
    public com.yourname.radaraddon.aps.CiwsTracerBurst clientTracers() {
        return clientTracers;
    }

    @Override
    public void setClientTracers(com.yourname.radaraddon.aps.CiwsTracerBurst burst) {
        clientTracers = burst;
    }

    @Override
    public float clientTargetDist() {
        return clientTargetDist;
    }

    @Override
    public AABB getRenderBoundingBox() {
        return new AABB(worldPosition).inflate(2.5, 3.0, 2.5);
    }

    public static void tick(Level level, BlockPos pos, BlockState state, AiCiwsBlockEntity be) {
        if (level.isClientSide) {
            be.tickClient();
            return;
        }
        if (!(level instanceof ServerLevel sl) || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
        be.tickServer(sl, pos, state);
    }

    private void tickClient() {
        if (Float.isNaN(renderYaw)) {
            renderYaw = yawDeg;
            prevRenderYaw = yawDeg;
            renderPitch = pitchDeg;
            prevRenderPitch = pitchDeg;
        }
        prevRenderYaw = renderYaw;
        prevRenderPitch = renderPitch;
        renderYaw = slewYaw(renderYaw, yawDeg, SLEW_YAW);
        renderPitch = slewPitch(renderPitch, pitchDeg, SLEW_PITCH);
        if (firing) clientFireAge++;
        else clientFireAge = Math.max(0f, clientFireAge - 2f);
    }

    public int eventAmmo() {return FIRE_BUDGET-fireUsed;}

    public void eventRestore() {
        var data=getPersistentData();
        if (!data.contains("eventGun")) return;
        fireUsed=data.getInt("eventSpent");
        coolLeft=data.getInt("eventCool");
        data.remove("eventSpent");
        data.remove("eventCool");
        data.remove("eventGun");
        data.remove("eventAmmoAt");
        boolean wasFiring=firing;
        assigned=null;
        assignedShipId=0;
        firing=false;
        targetDist=0;
        setChanged();
        if (wasFiring && level instanceof ServerLevel) sync();
    }

    private void tickServer(ServerLevel level, BlockPos pos, BlockState state) {
        var node=com.yourname.radaraddon.eventplatform.air.EventAir.node(level,pos);
        boolean daily=getPersistentData().hasUUID("DailyUnit");
        if (node==null ? getPersistentData().contains("eventFixture")
                || daily && getPersistentData().getLong("DailyUntil") < level.getGameTime()
                || com.yourname.radaraddon.eventplatform.air.EventAir.boundGun(level,pos)
                : !node.controls(level,this)) {
            eventRestore();
            boolean wasFiring=firing;
            assigned=null;
            assignedShipId=0;
            firing=false;
            targetDist=0;
            if (wasFiring) sync();
            return;
        }
        if (node==null) eventRestore();
        else {
            var data=getPersistentData();
            if (!node.key().equals(data.getString("eventGun"))) {
                eventRestore();
                data.putString("eventGun",node.key());
                data.putInt("eventSpent",fireUsed);
                data.putInt("eventCool",coolLeft);
                data.putLong("eventAmmoAt",level.getGameTime());
                fireUsed=coolLeft=0;
                setChanged();
            }
            int interval=Math.max(20,20*com.yourname.radaraddon.eventplatform.EventPlatform.data(level.getServer()).refill);
            long elapsed=level.getGameTime()-data.getLong("eventAmmoAt");
            if (elapsed>=interval || elapsed<0) {
                data.putLong("eventAmmoAt",level.getGameTime());
                fireUsed=coolLeft=0;
                setChanged();
            }
        }
        if (coolLeft > 0) coolLeft--;
        boolean canShoot = coolLeft <= 0 && fireUsed < FIRE_BUDGET;
        boolean wantFire = false;
        if (--campaignCheck <= 0) {
            boolean was = campaign;
            campaign = com.yourname.radaraddon.campaign.CampaignCiws.owns(level, pos);
            campaignCheck = 20;
            if (was != campaign) { assigned = null; assignedShipId = 0L; }
        }
        Entity threat;
        CiwsVsTargeting.Aim shipAim;
        if (node!=null) {
            threat=node.missile(level);
            shipAim=threat==null ? node.hull(level) : null;
            assigned=threat==null?null:threat.getUUID();
            assignedShipId=shipAim==null?0:shipAim.shipId();
        } else if (daily) {
            threat=null;
            shipAim=com.yourname.radaraddon.campaign.DailyDefense.flakAim(level,muzzleWorld(level,pos),getPersistentData());
            assigned=null;
            assignedShipId=shipAim==null?0:shipAim.shipId();
        } else if (campaign && !com.yourname.radaraddon.campaign.CampaignCiws.canFire(level, pos)) {
            threat = null;
            shipAim = null;
            assigned = null;
            assignedShipId = 0;
        } else if (campaign) {
            Vec3 muzzle = muzzleWorld(level, pos);
            shipAim = com.yourname.radaraddon.campaign.CampaignCiws.pickShip(level, muzzle, assignedShipId);
            net.minecraft.server.level.ServerPlayer person =
                    com.yourname.radaraddon.campaign.CampaignCiws.pickPerson(level, muzzle, assigned);
            // nearest of the two: a player on foot next to the guns before a hull 250 blocks out
            if (person != null && (shipAim == null || person.position().distanceTo(muzzle) < shipAim.dist())) shipAim = null;
            else person = null;
            threat = person;
            assigned = person != null ? person.getUUID() : null;
            assignedShipId = shipAim != null ? shipAim.shipId() : 0L;
        } else {
            threat = resolveThreat(level, pos);
            shipAim = threat == null ? resolveShipAim(level, pos) : null;
        }
        if (threat != null || shipAim != null) {
            Vec3 mz = muzzleWorld(level, pos);
            targetDist = (float) Math.min(320.0, threat != null ? threat.position().distanceTo(mz) : shipAim.dist());
        } else {
            targetDist = 0f;
        }
        if (threat != null) {
            restHold = 0;
            wantFire = trackAndMaybeFire(level, pos, threat, canShoot);
        } else if (shipAim != null) {
            restHold = 0;
            wantFire = trackAndMaybeFireShip(level, pos, shipAim, canShoot);
        } else {
            if (++restHold >= REST_HOLD_TICKS) {
                slewTo(restYaw(state), 0f);
            }
        }
        if (wantFire) {
            if (daily) getPersistentData().putLong("DailyFired",level.getGameTime());
            fireUsed++;
            if (fireUsed >= FIRE_BUDGET) {
                if (node==null) {
                    coolLeft = COOL_TICKS;
                    fireUsed = 0;
                }
                wantFire = false;
            }
        }
        boolean fireChanged = wantFire != lastFiring;
        lastFiring = wantFire;
        firing = wantFire;
        if (firing) fireAge++;
        else fireAge = 0;
        playFiringSounds(level, pos, fireChanged);
        if (syncCooldown > 0) syncCooldown--;
        boolean moving = Math.abs(Mth.wrapDegrees(yawDeg - lastSentYaw)) > 0.35f
                || Math.abs(pitchDeg - lastSentPitch) > 0.35f;
        if (fireChanged || (syncCooldown == 0 && (firing || moving || level.getGameTime() % 10 == 0))) {
            sync();
            syncCooldown = firing ? 4 : 2;
        }
    }

    private void playFiringSounds(ServerLevel level, BlockPos pos, boolean fireChanged) {
        Vec3 muzzle = muzzleWorld(level, pos);
        if (firing) {
            if (fireChanged) {
                float pitch = (float) Mth.nextDouble(level.random, 0.97, 1.03);
                level.playSound(null, muzzle.x, muzzle.y, muzzle.z,
                        ModSounds.CIWS_FIRE.get(), SoundSource.BLOCKS, 1.25f, pitch);
                level.playSound(null, muzzle.x, muzzle.y, muzzle.z,
                        ModSounds.CIWS_FIRE_FAR.get(), SoundSource.BLOCKS, 1.15f, pitch);
                fireSfxCool = FIRE_START_HOLD;
            } else if (fireSfxCool <= 0) {
                float pitch = (float) Mth.nextDouble(level.random, 0.98, 1.02);
                level.playSound(null, muzzle.x, muzzle.y, muzzle.z,
                        ModSounds.CIWS_FIRE_LOOP.get(), SoundSource.BLOCKS, 1.2f, pitch);
                level.playSound(null, muzzle.x, muzzle.y, muzzle.z,
                        ModSounds.CIWS_FIRE_LOOP_FAR.get(), SoundSource.BLOCKS, 1.1f, pitch);
                fireSfxCool = FIRE_LOOP_PERIOD;
            } else {
                fireSfxCool--;
            }
        } else {
            if (fireChanged) {
                level.playSound(null, muzzle.x, muzzle.y, muzzle.z,
                        ModSounds.CIWS_SPINDOWN.get(), SoundSource.BLOCKS, 1.2f, 1.0f);
            }
            fireSfxCool = 0;
        }
    }

    private Entity resolveThreat(ServerLevel level, BlockPos pos) {
        if (assigned != null) {
            Entity e = com.yourname.radaraddon.ActiveMissileIndex.resolve(level, assigned);
            if (isUsableThreat(level, pos, e)) return e;
            assigned = null;
        }
        Vec3 muzzle = muzzleWorld(level, pos);
        List<ActiveMissileSnap> hits = new ArrayList<>(ActiveMissileIndex.query(level, muzzle, CombatRangeConfig.CIWS_RANGE));
        if (hits.size() > 24) {
            hits.sort(Comparator.comparingDouble(s -> s.pos().distanceToSqr(muzzle)));
            hits = hits.subList(0, 24);
        }
        Entity best = null;
        double bestScore = Double.MAX_VALUE;
        for (var entry : hits) {
            Entity e = com.yourname.radaraddon.ActiveMissileIndex.resolve(level, entry.id());
            if (!isUsableThreat(level, pos, e)) continue;
            double dist = e.position().distanceTo(muzzle);
            Vec3 toMuzzle = muzzle.subtract(e.position());
            double closing = 0.0;
            Vec3 vel = e.getDeltaMovement();
            if (vel.lengthSqr() > 1.0e-8 && toMuzzle.lengthSqr() > 1.0e-8) {
                closing = vel.normalize().dot(toMuzzle.normalize());
            }
            double score = dist - closing * 80.0;
            if (score < bestScore) {
                bestScore = score;
                best = e;
            }
        }
        if (best != null) {
            assigned = best.getUUID();
        }
        return best;
    }

    private CiwsVsTargeting.Aim resolveShipAim(ServerLevel level, BlockPos pos) {
        Vec3 muzzle = muzzleWorld(level, pos);
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
        long ownId = ship != null ? VS2ReflectionHelper.getShipId(ship) : 0L;
        CiwsVsTargeting.Aim aim = AiCiwsTargeting.pickAircraft(level, muzzle, ownId, assignedShipId);
        assignedShipId = aim != null ? aim.shipId() : 0L;
        return aim;
    }

    private boolean isUsableThreat(ServerLevel level, BlockPos pos, Entity e) {
        if (e == null || !e.isAlive()) return false;
        if (!ApsInterceptorGuidance.isValidThreat(e)) return false;
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
        long shipId = ship != null ? VS2ReflectionHelper.getShipId(ship) : 0L;
        Vec3 muzzle = muzzleWorld(level, pos);
        if (!AiCiwsTargeting.isPlayerMissile(level, shipId, muzzle, e)) return false;
        return e.position().distanceTo(muzzle) <= CombatRangeConfig.CIWS_RANGE + 8;
    }

    private boolean trackAndMaybeFire(ServerLevel level, BlockPos pos, Entity threat, boolean allowFire) {
        Vec3 muzzleW = muzzleWorld(level, pos);
        Vec3 aimW = leadPoint(muzzleW, threat);
        Vec3 aimLocal = toShipyard(level, pos, aimW);
        Vec3 muzzleLocal = toShipyard(level, pos, muzzleW);
        Vec3 dir = aimLocal.subtract(muzzleLocal);
        double horiz = Math.sqrt(dir.x * dir.x + dir.z * dir.z);
        if (horiz < 1e-4 && Math.abs(dir.y) < 1e-4) return false;
        float targetYaw = (float) (Mth.atan2(-dir.x, dir.z) * (180.0 / Math.PI));
        float targetPitch = (float) (Mth.atan2(-dir.y, horiz) * (180.0 / Math.PI));
        targetPitch = Mth.clamp(targetPitch, PITCH_MIN, PITCH_MAX);
        slewTo(targetYaw, targetPitch);
        float elevSin = (float) (dir.y / Math.max(1e-4, dir.length()));
        if (elevSin > 0.9994f || elevSin < -0.64f) return false;
        if (Math.abs(Mth.wrapDegrees(targetYaw - yawDeg)) > 6.5f) return false;
        if (Math.abs(targetPitch - pitchDeg) > 6.5f) return false;
        if (!losClear(level, muzzleW, aimW, threat.getUUID(), 0L, false)) return false;
        if (!allowFire) return false;
        return fireRound(level, muzzleW, aimW, threat);
    }

    private boolean trackAndMaybeFireShip(ServerLevel level, BlockPos pos, CiwsVsTargeting.Aim threat,
                                          boolean allowFire) {
        Vec3 muzzleW = muzzleWorld(level, pos);
        Vec3 aimW = leadPoint(muzzleW, threat.pos(), threat.velTick());
        Vec3 aimLocal = toShipyard(level, pos, aimW);
        Vec3 muzzleLocal = toShipyard(level, pos, muzzleW);
        Vec3 dir = aimLocal.subtract(muzzleLocal);
        double horiz = Math.sqrt(dir.x * dir.x + dir.z * dir.z);
        if (horiz < 1e-4 && Math.abs(dir.y) < 1e-4) return false;
        float targetYaw = (float) (Mth.atan2(-dir.x, dir.z) * (180.0 / Math.PI));
        float targetPitch = (float) (Mth.atan2(-dir.y, horiz) * (180.0 / Math.PI));
        targetPitch = Mth.clamp(targetPitch, PITCH_MIN, PITCH_MAX);
        slewTo(targetYaw, targetPitch);
        float elevSin = (float) (dir.y / Math.max(1e-4, dir.length()));
        if (elevSin > 0.9998f) return false;
        if (elevSin < -0.82f) return false;
        if (Math.abs(Mth.wrapDegrees(targetYaw - yawDeg)) > 16f) return false;
        if (Math.abs(targetPitch - pitchDeg) > 16f) return false;
        if (!losClear(level, muzzleW, threat.pos(), null, threat.shipId(), true)) return false;
        if (!allowFire) return false;
        return fireRoundShip(level, muzzleW, aimW, threat);
    }

    private boolean fireRound(ServerLevel level, Vec3 muzzle, Vec3 aim, Entity threat) {
        if (aim.subtract(muzzle).lengthSqr() < 1e-8) return false;
        var spark = MianbaosModernwarfareModParticleTypes.SPARK.get();
        if (spark != null) {
            level.sendParticles(spark, muzzle.x, muzzle.y, muzzle.z, 2, 0.12, 0.12, 0.12, 0.04);
        }
        level.sendParticles(ParticleTypes.POOF, muzzle.x, muzzle.y, muzzle.z, 1, 0.08, 0.08, 0.08, 0.02);
        if (threat instanceof net.minecraft.server.level.ServerPlayer person) {   // campaign CIWS on a player (not in a VS vehicle)
            if (com.yourname.radaraddon.campaign.CampaignCiws.hitPerson(level, person, muzzle) && spark != null) {
                Vec3 p = person.position().add(0, person.getBbHeight() * 0.5, 0);
                level.sendParticles(spark, p.x, p.y, p.z, 2, 0.2, 0.3, 0.2, 0.06);
            }
            return true;
        }
        double dist = threat.position().distanceTo(muzzle);
        boolean bomb = isBombThreat(threat);
        int need = bomb ? CombatRangeConfig.CIWS_HITS_BOMB : CombatRangeConfig.CIWS_HITS_MISSILE;
        float pk = Mth.clamp((float) (0.88 - dist / CombatRangeConfig.CIWS_RANGE * 0.62), 0.18f, 0.9f);
        if (bomb) pk *= CombatRangeConfig.CIWS_PK_BOMB_SCALE;
        if (level.random.nextFloat() > pk) return true;
        int hits = threat.getPersistentData().getInt(NBT_HITS) + 1;
        threat.getPersistentData().putInt(NBT_HITS, hits);
        if (hits < need) return true;
        Vec3 p = threat.position();
        if (spark != null) {
            level.sendParticles(spark, p.x, p.y, p.z, 6, 0.3, 0.3, 0.3, 0.08);
        }
        level.sendParticles(ParticleTypes.SMOKE, p.x, p.y, p.z, 4, 0.25, 0.25, 0.25, 0.02);
        level.sendParticles(ParticleTypes.EXPLOSION, p.x, p.y, p.z, 1, 0, 0, 0, 0);
        level.playSound(null, BlockPos.containing(p), net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE,
                SoundSource.BLOCKS, 2.4f, 1.15f);
        ActiveMissileIndex.remove(level, threat.getUUID());
        MissileChaseChunkSupport.notifyDestroyed(level, threat.getId());
        threat.discard();
        assigned = null;
        return true;
    }

    private boolean fireRoundShip(ServerLevel level, Vec3 muzzle, Vec3 aim, CiwsVsTargeting.Aim threat) {
        if (aim.subtract(muzzle).lengthSqr() < 1e-8) return false;
        var spark = MianbaosModernwarfareModParticleTypes.SPARK.get();
        if (spark != null) {
            level.sendParticles(spark, muzzle.x, muzzle.y, muzzle.z, 2, 0.12, 0.12, 0.12, 0.04);
        }
        level.sendParticles(ParticleTypes.POOF, muzzle.x, muzzle.y, muzzle.z, 1, 0.08, 0.08, 0.08, 0.02);
        double dist = threat.dist();
        double range = campaign ? com.yourname.radaraddon.campaign.CampaignCiws.RANGE : CombatRangeConfig.CIWS_AIR_RANGE;
        float pk = Mth.clamp((float) (0.92 - dist / range * 0.28), 0.58f, 0.95f);
        if (level.random.nextFloat() > pk) return true;
        Vec3 p = threat.pos();
        if (spark != null) {
            level.sendParticles(spark, p.x, p.y, p.z, 4, 0.25, 0.25, 0.25, 0.08);
        }
        level.sendParticles(ParticleTypes.SMOKE, p.x, p.y, p.z, 3, 0.2, 0.2, 0.2, 0.02);
        CiwsVsTargeting.applyHit(level, muzzle, p, threat.shipId(), true,worldPosition);
        return true;
    }

    private static boolean isBombThreat(Entity e) {
        if (BombFallAudio.isBombClass(e)) return true;
        if (e == null) return false;
        String n = (e.getType().toShortString() + " " + e.getClass().getSimpleName()).toLowerCase();
        return (n.contains("bomb") || n.contains("jdam") || n.contains("highresistance"))
                && !n.contains("cruise");
    }

    private static Vec3 leadPoint(Vec3 muzzle, Entity threat) {
        Vec3 tgt = threat.position().add(0, threat.getBbHeight() * 0.5, 0);
        return leadPoint(muzzle, tgt, threat.getDeltaMovement());
    }

    private static Vec3 leadPoint(Vec3 muzzle, Vec3 tgt, Vec3 vel) {
        Vec3 rel = tgt.subtract(muzzle);
        double t = interceptTime(rel, vel, MUZZLE);
        return tgt.add(vel.scale(t));
    }

    private static double interceptTime(Vec3 rel, Vec3 vel, double muzzle) {
        double a = vel.lengthSqr() - muzzle * muzzle;
        double b = 2.0 * rel.dot(vel);
        double c = rel.lengthSqr();
        if (Math.abs(a) < 1e-6) {
            if (Math.abs(b) < 1e-6) return 0;
            double t = -c / b;
            return t > 0 ? t : 0;
        }
        double disc = b * b - 4 * a * c;
        if (disc < 0) return 0;
        double s = Math.sqrt(disc);
        double t1 = (-b + s) / (2 * a);
        double t2 = (-b - s) / (2 * a);
        double t = Double.POSITIVE_INFINITY;
        if (t1 > 0.05) t = t1;
        if (t2 > 0.05 && t2 < t) t = t2;
        return Double.isFinite(t) ? t : 0;
    }

    private boolean losClear(ServerLevel level, Vec3 from, Vec3 to, UUID threatUuid, long shipId, boolean vsShip) {
        long now = level.getGameTime();
        boolean same = vsShip
                ? (shipId != 0L && shipId == losShipId)
                : (threatUuid != null && threatUuid.equals(losUuid));
        if (same && now < losUntil) return losLast;
        boolean ok;
        if (vsShip) {
            Object own = VS2ReflectionHelper.getShipManagingPos(level, worldPosition);
            long ownId = own != null ? VS2ReflectionHelper.getShipId(own) : 0L;
            ok = CiwsVsTargeting.clearLos(level, from, to, ownId, shipId);
        } else {
            WorldShipRayHit hit = WorldShipRayClip.clipWorld(level, from, to);
            ok = hit.miss() || hit.location().distanceToSqr(to) < 2.25;
        }
        losUuid = vsShip ? null : threatUuid;
        losShipId = vsShip ? shipId : 0L;
        losUntil = now + 4;
        losLast = ok;
        return ok;
    }

    private static Vec3 muzzleWorld(ServerLevel level, BlockPos pos) {
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
        if (ship != null) {
            Vec3 w = VS2ReflectionHelper.shipyardPosToWorld(ship, pos.getX() + 0.5, pos.getY() + 1.5, pos.getZ() + 0.5);
            if (w != null) return w;
        }
        return VsShipCache.getBlockWorldPos(level, pos).add(0, 1.0, 0);
    }

    private static Vec3 toShipyard(ServerLevel level, BlockPos pos, Vec3 world) {
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
        if (ship != null) {
            Vec3 y = VS2ReflectionHelper.worldPosToShipyard(ship, world.x, world.y, world.z);
            if (y != null) return y;
        }
        return world;
    }

    public static float restYaw(BlockState state) {
        if (state == null || !state.hasProperty(AiCiwsBlock.FACING)) {
            return CiwsBlockEntity.restYaw(state);
        }
        Direction d = state.getValue(AiCiwsBlock.FACING);
        return switch (d) {
            case SOUTH -> 0f;
            case WEST -> 90f;
            case EAST -> -90f;
            default -> 180f;
        };
    }

    private void slewTo(float targetYaw, float targetPitch) {
        yawDeg = slewYaw(yawDeg, targetYaw, SLEW_YAW);
        pitchDeg = slewPitch(pitchDeg, Mth.clamp(targetPitch, PITCH_MIN, PITCH_MAX), SLEW_PITCH);
    }

    private static float slewYaw(float current, float target, float maxStep) {
        float d = Mth.wrapDegrees(target - current);
        if (Math.abs(d) <= maxStep) return Mth.wrapDegrees(target);
        return Mth.wrapDegrees(current + Math.signum(d) * maxStep);
    }

    private static float slewPitch(float current, float target, float maxStep) {
        float d = target - current;
        if (Math.abs(d) <= maxStep) return target;
        return current + Math.signum(d) * maxStep;
    }

    private void sync() {
        lastSentYaw = yawDeg;
        lastSentPitch = pitchDeg;
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putFloat("Yaw", yawDeg);
        tag.putFloat("Pitch", pitchDeg);
        tag.putBoolean("Fire", firing);
        tag.putInt("fireUsed", fireUsed);
        tag.putInt("coolLeft", coolLeft);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("Yaw")) yawDeg = tag.getFloat("Yaw");
        if (tag.contains("Pitch")) pitchDeg = tag.getFloat("Pitch");
        firing = tag.contains("Fire") && tag.getBoolean("Fire");
        fireUsed = Mth.clamp(tag.getInt("fireUsed"), 0, FIRE_BUDGET);
        coolLeft = Math.max(0, tag.getInt("coolLeft"));
        if (tag.contains("TgtD")) clientTargetDist = tag.getFloat("TgtD");
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = super.getUpdateTag();
        tag.putFloat("Yaw", yawDeg);
        tag.putFloat("Pitch", pitchDeg);
        tag.putBoolean("Fire", firing);
        // client sync only (not saved): where the renderer's fake rounds end
        tag.putFloat("TgtD", targetDist);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}

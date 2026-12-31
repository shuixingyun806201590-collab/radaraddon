package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.bread.cannon.AaLauncherAmmo;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.bread.rpg.BreadRpgRules;
import com.yourname.radaraddon.bread.rpg.BreadRpgCollision;
import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.eo.OpticalObscurants;
import com.yourname.radaraddon.eo.OpticalChannel;
import com.yourname.radaraddon.bread.cannon.ManpadsLauncherOps;
import com.yourname.radaraddon.bread.entity.AntiairmissiletansheEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import com.yourname.radaraddon.guidance.aam.IrCaptureKey;
import com.yourname.radaraddon.guidance.aam.IrCaptureSession;
import com.yourname.radaraddon.guidance.ir.IrCue;
import com.yourname.radaraddon.guidance.ir.IrHeatSource;
import com.yourname.radaraddon.guidance.ir.IrRackSeeker;
import com.yourname.radaraddon.guidance.ir.IrRackView;
import com.yourname.radaraddon.guidance.ir.IrSeekerFlight;
import com.yourname.radaraddon.guidance.ir.IrSeekerSpec;
import com.yourname.radaraddon.rcws.RcwsFireFx;
import com.yourname.radaraddon.rcws.RcwsGuns;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import com.yourname.radaraddon.vs2.WorldShipRayKind;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.Vec3;

import java.util.Random;

/**
 * PL-016 S8: the soldier's shots, server side. Gunners: this mod's own hitscan (SoldierShot scatter, WorldShipRayClip for blocks
 * and VS hulls, players' boxes for bodies; first thing met takes the round) - a player takes the kind's damage as the soldier's
 * mob attack (armour applies, vanilla hurt immunity applies), a VS hull only a rare chip of a soft block (RcwsGuns.chipSoft:
 * hardness <= 2), world blocks nothing. With Musket Mod installed its bullet entity carries the round instead (SoldierMusket). Muzzle smoke / impact specks are SoldierFx (vanilla particles); the shot sound is Musket Mod's musket shot (shipped
 * with this mod, user 11-06) pitched per kind, the miss crack its bullet fly-by. Shoulder SAM: this mod's own
 * man-portable IR missile (AntiairmissiletansheEntity, as ManpadsLauncherOps fires it) cued by the soldier's own MANPADS seeker
 * on the chosen aircraft. Top-level class; server thread.
 */
public final class SoldierFire {
    private static final long SEEKER_RACK = 0x534f4c4449455200L;   // "SOLDIER"
    static final float[] PITCH = {1.25f, 1.0f, 0.7f, 1.0f, 1.0f}, VOLUME = {1.6f, 2.0f, 2.6f, 2.0f, 2.0f};

    private SoldierFire() {}

    /** Muzzle point: eye height less a little, a little ahead along the aim. */
    static Vec3 muzzle(SoldierBody soldier, Vec3 aim) {
        var s = soldier.mob();
        Vec3 eye = s.getEyePosition().subtract(0, 0.25, 0);
        Vec3 d = aim.subtract(eye);
        return d.lengthSqr() < 1e-6 ? eye : eye.add(d.normalize().scale(0.7));
    }

    /** SOLDIER-4D2a: NPC bodies a round is tested against at most (the shooter's other side, nearest). */
    static final int NPC_BODIES = 8;

    /**
     * SOLDIER-4B3: a hit on another side's soldier goes into the shooter's burst (SoldierBurst); a sum on another target pending is
     * dealt first. ball: a Musket Mod bullet (its sum ignores the burst's end).
     */
    static void addHit(ServerLevel l, SoldierMob shooter, net.minecraft.world.entity.LivingEntity target, float dmg, boolean ball) {
        long now = l.getGameTime();
        SoldierBurst b = shooter.burst();
        if (b.stale(now)) b.clear();
        if (b.add(target.getId(), dmg, now, ball)) {
            deal(l, shooter, b.take(now));
            if (!shooter.isAlive()) return;   // killed back by that sum (review S4): nothing more into a dead shooter's burst
            b.add(target.getId(), dmg, now, ball);
        }
    }

    /**
     * SOLDIER-4B3: the shooter's burst when due (burstOver: its burst ended) - dealt as one hit; stale: dropped. False when the
     * shooter died meanwhile (a kill that killed it back): no shot this tick.
     */
    static boolean settle(ServerLevel l, SoldierMob shooter, boolean burstOver) {
        if (!shooter.burstPending()) return true;
        long now = l.getGameTime();
        SoldierBurst b = shooter.burst();
        if (b.stale(now)) {
            if (SoldierMob.DEBUG) com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[Soldier] burst of {} dropped (stale)", shooter.getId());
            b.clear();
            return true;
        }
        if (b.due(now, burstOver)) deal(l, shooter, b.take(now));
        return shooter.isAlive();
    }

    /** SOLDIER-4B3: a dying shooter's pending sum lands (not when stale). */
    static void flush(SoldierMob shooter) {
        if (!shooter.burstPending() || !(shooter.level() instanceof ServerLevel l)) return;
        SoldierBurst b = shooter.burst();
        if (b.stale(l.getGameTime())) { b.clear(); return; }
        deal(l, shooter, b.take(l.getGameTime()));
    }

    /** One sum {target id, total, hits}: a mob attack of the total on the target if it is still alive here; else dropped. */
    private static void deal(ServerLevel l, SoldierMob shooter, float[] t) {
        if (t == null) return;
        net.minecraft.world.entity.Entity e = l.getEntity((int) t[0]);
        if (!(e instanceof net.minecraft.world.entity.LivingEntity target) || !target.isAlive()) return;
        float before = target.getHealth();
        boolean hurt = target.hurt(l.damageSources().mobAttack(shooter), t[1]);
        if (SoldierMob.DEBUG) com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[Soldier] npc hit {} side {} -> {} side {} dmg {} hits {} dealt {} hurt {} health {}",
                shooter.getId(), shooter.side(), target.getId(), target instanceof SoldierBody b ? b.side() : SoldierSide.NONE, t[1], (int) t[2],
                before - target.getHealth(), hurt, target.getHealth());
    }

    /** Debug (harness, -Dradaraddon.soldier.debug=true): a round on another side's soldier. */
    static void npcHit(SoldierBody shooter, net.minecraft.world.entity.LivingEntity target, int kind, boolean hurt) {
        if (SoldierMob.DEBUG) com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[Soldier] npc hit {} side {} -> {} side {} dmg {} hurt {} health {}",
                shooter.mob().getId(), shooter.side(), target.getId(), target instanceof SoldierBody b ? b.side() : SoldierSide.NONE, SoldierKind.NPC_DAMAGE[kind], hurt, target.getHealth());
    }

    /** One round from a gunner at the aim point. Returns what it met (SoldierShot.MISS/BODY/BLOCK/HULL). */
    static int shoot(ServerLevel l, SoldierBody soldier, Vec3 aim, boolean walking, Random rng) {
        return shoot(l, soldier, aim, walking, Integer.MAX_VALUE, rng);
    }

    /** onTarget: ticks since this target was first seen (SOLDIER-2: the first second is looser, no instant lock). */
    static int shoot(ServerLevel l, SoldierBody soldier, Vec3 aim, boolean walking, int onTarget, Random rng) {
        return shoot(l,soldier,aim,walking,onTarget,rng,null);
    }

    static int shoot(ServerLevel l,SoldierBody soldier,Vec3 aim,boolean walking,int onTarget,Random rng,Vec3 raised) {
        var s = soldier.mob();
        int kind = soldier.kind();
        if (SoldierKind.launcher(kind) || !VS2ReflectionHelper.isLiveMinecraftLevel(l)) return SoldierShot.MISS;
        Vec3 from = raised == null ? muzzle(soldier, aim) : raised;
        // Blind shots already check the vertical lift. Normal shots also lower to shoulder height.
        Vec3 eye = s.getEyePosition();
        Vec3 shoulder = raised == null ? eye.subtract(0, .25, 0) : eye;
        if (raised == null && !WorldShipRayClip.clip(l, eye, shoulder, 0L).miss()) return SoldierShot.MISS;
        if (!WorldShipRayClip.clip(l, shoulder, from, 0L).miss()
                || !l.noCollision(new net.minecraft.world.phys.AABB(from, from).inflate(.025))) return SoldierShot.MISS;
        soldier.fired();   // SOLDIER-4A-S: a round leaves the barrel (hit or miss): the clients draw the kick
        if (SoldierMob.DEBUG) com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[Soldier] shot {} kind {}", s.getId(), kind);   // SOLDIER-4B3
        int kit=s instanceof SoldierMob member?member.kit():0;
        boolean shells=kit==1 || kit==2;
        double range = shells?75:kit==3?250:kit==5?170:SoldierKind.RANGE[kind];
        float power=SoldierKind.kitPower(kit);
        double[] d = SoldierShot.scatter(new double[]{from.x, from.y, from.z}, new double[]{aim.x, aim.y, aim.z}, SoldierShot.sigma(kind, walking, from.distanceTo(aim), onTarget)*(kit==3?.24:shells?.72:1), rng);
        Vec3 dir = new Vec3(d[0], d[1], d[2]);
        Vec3 end = from.add(dir.scale(range));
        WorldShipRayHit hit = WorldShipRayClip.clip(l, from, end, 0L);
        boolean struck = hit != null && hit.kind() != WorldShipRayKind.MISS && hit.location() != null;
        double blockAt = struck ? from.distanceTo(hit.location()) : -1;
        net.minecraft.world.entity.LivingEntity body = null;
        double bodyAt = -1;
        double[] o = {from.x, from.y, from.z};
        // SOLDIER-4D2a: players only where this side may hit them (the player's soldiers' rounds pass through players)
        if (SoldierSide.hittable(soldier.side(), true, SoldierSide.NONE)) for (ServerPlayer p : SoldierPlayers.of(l)) {
            if (!p.isAlive() || p.isSpectator()) continue;
            var b = p.getBoundingBox().inflate(0.1);
            double t = SoldierShot.enter(o, d, new double[]{b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ}, range);
            if (t >= 0 && (bodyAt < 0 || t < bodyAt)) { bodyAt = t; body = p; }
        }
        // SOLDIER-4D2a: the other side's nearest soldiers (at most NPC_BODIES boxes a round)
        var nearby=SoldierBodies.hostiles(l,soldier,range,NPC_BODIES);
        for (SoldierMob n : nearby) {
            var b = n.getBoundingBox().inflate(0.1);
            double t = SoldierShot.enter(o, d, new double[]{b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ}, range);
            if (t >= 0 && (bodyAt < 0 || t < bodyAt)) { bodyAt = t; body = n; }
        }
        int met = SoldierShot.judge(bodyAt, blockAt, struck && hit.kind() == WorldShipRayKind.SHIP);
        float volume = VOLUME[kind], pitch = PITCH[kind] * (0.95f + rng.nextFloat() * 0.1f);
        // user 11-06: Musket Mod installed -> its bullet carries the round (bodies, blocks, fly-by and hit sounds); a VS hull's chip
        // stays ours (its bullet does not touch ship blocks the way RcwsGuns.chipSoft does)
        // Only legacy guns delegate. A foreign projectile would use the base role's
        // damage a second time or bypass the per-kit range curve.
        boolean musket = kit==0 && SoldierMusket.fire(l, soldier, from, dir, SoldierKind.DAMAGE[kind], volume, pitch);
        Vec3 at;
        switch (met) {
            case SoldierShot.BODY:
                at = from.add(dir.scale(bodyAt));
                if(!musket && !shells)strike(l,soldier,body,kind,power);
                break;
            case SoldierShot.HULL:
                at = hit.location();
                // SOLDIER-4D2a: only the campaign's rounds chip a hull (the player's soldiers never hurt players' vehicles)
                if (soldier.side() == SoldierSide.ENEMY && rng.nextDouble() < SoldierKind.VEHICLE_CHIP[kind]) RcwsGuns.chipSoft(l, from, hit);
                break;
            case SoldierShot.BLOCK:
                at = hit.location();
                break;
            default:
                at = end;
        }
        // The central trace drives the single visual effect even when a peripheral pellet connects.
        boolean pelletHit=shells && pellets(l,soldier,kind,from,o,d,nearby,met==SoldierShot.BODY?body:null,bodyAt,rng);
        if(!musket)for(SoldierMob n:nearby)if(n!=body)SoldierFlyby.pass(n,from,at,l.getGameTime());
        SoldierFx.shot(l, from, dir, at, met, kind == SoldierKind.LMG, musket);
        if (musket) return met;   // its smoke, shot sound, fly-by and hit effects
        if (met == SoldierShot.HULL || met == SoldierShot.BLOCK) hitSfx(l, hit, at, dir);   // SFX-HIT-1 card 3.2-9 (only without Musket Mod, L2)
        l.playSound(null, from.x, from.y, from.z, MianbaosModernwarfareModSounds.MUSKET_FIRE.get(), SoundSource.HOSTILE, volume, pitch);
        if (met != SoldierShot.BODY) flyby(l, from, dir, at);
        return pelletHit?SoldierShot.BODY:met;
    }

    private static void strike(ServerLevel l,SoldierBody soldier,net.minecraft.world.entity.LivingEntity body,int kind,float scale){
        var s=soldier.mob();
        if (body instanceof ServerPlayer) body.hurt(SoldierDamage.source(l, soldier), SoldierKind.PLAYER_DAMAGE[kind] * scale);
        else if (s instanceof SoldierMob shooter) addHit(l, shooter, body, SoldierKind.NPC_DAMAGE[kind] * scale, false);
        else npcHit(soldier,body,kind,body.hurt(l.damageSources().mobAttack(s),SoldierKind.NPC_DAMAGE[kind]*scale));
    }

    // Reuse the hostile list. Cast against terrain and VS only for pellets crossing a
    // body, and only up to that body. One damage event per victim, one sound per shell.
    private static boolean pellets(ServerLevel l,SoldierBody soldier,int kind,Vec3 from,double[] origin,double[] axis,
            java.util.List<SoldierMob> nearby,net.minecraft.world.entity.LivingEntity central,double distance,Random rng){
        java.util.List<net.minecraft.world.entity.LivingEntity> targets=new java.util.ArrayList<>(nearby);
        if(SoldierSide.hittable(soldier.side(),true,SoldierSide.NONE))
            for(ServerPlayer p:SoldierPlayers.of(l))if(p.isAlive() && !p.isSpectator() && p.distanceToSqr(from)<=77*77)targets.add(p);
        if(targets.isEmpty())return false;
        double[][] boxes=new double[targets.size()][];
        float[] weights=new float[targets.size()];
        for(int j=0;j<targets.size();j++){
            var entity=targets.get(j);var b=entity.getBoundingBox().inflate(.1);
            boxes[j]=new double[]{b.minX,b.minY,b.minZ,b.maxX,b.maxY,b.maxZ};
            if(entity==central)weights[j]=SoldierShot.pelletScale(distance);
        }
        double rotation=rng.nextDouble()*Math.PI*2;
        for(int k=1;k<SoldierShot.PELLETS;k++){
            var ray=SoldierShot.pellet(axis,k,rotation);
            double best=75;int victim=-1;
            for(int j=0;j<boxes.length;j++){
                double t=SoldierShot.enter(origin,ray,boxes[j],best);
                if(t>=0 && t<=best){best=t;victim=j;}
            }
            if(victim<0)continue;
            var end=from.add(ray[0]*best,ray[1]*best,ray[2]*best);
            var block=WorldShipRayClip.clip(l,from,end,0L);
            if(block!=null && block.miss())weights[victim]+=SoldierShot.pelletScale(best);
        }
        boolean hit=false;
        for(int j=0;j<weights.length && soldier.mob().isAlive();j++)if(weights[j]>0 && targets.get(j).isAlive()){
            strike(l,soldier,targets.get(j),kind,weights[j]);hit=true;
        }
        return hit;
    }

    /** SFX-HIT-1: a soldier's round on a hull / block (steel = NONPEN, else SURFACE; SMALL); unloaded / no block = nothing. */
    private static void hitSfx(ServerLevel l, WorldShipRayHit hit, Vec3 at, Vec3 dir) {
        if (hit == null || at == null) return;
        com.yourname.radaraddon.sfx.hit.HitSfxMaterial m = com.yourname.radaraddon.sfx.hit.HitSfxProbe.material(l, hit.blockPos(), null);
        if (m == null) return;
        // VFX-HIT-1 review 8.1-1: world point -> shipyard point on a ship (ship anchor)
        Vec3 yard = com.yourname.radaraddon.vs2.ShipAnchor.storagePoint(l, hit.shipId(), at);
        com.yourname.radaraddon.sfx.hit.HitSfxService.report(l, yard,
                m == com.yourname.radaraddon.sfx.hit.HitSfxMaterial.STEEL ? com.yourname.radaraddon.sfx.hit.HitSfxKind.NONPEN
                        : com.yourname.radaraddon.sfx.hit.HitSfxKind.SURFACE, m, com.yourname.radaraddon.sfx.hit.HitSfxCaliber.SMALL,
                com.yourname.radaraddon.sfx.hit.HitSfxEvent.ORIGIN_SOLDIER, 40.0, null, dir,
                com.yourname.radaraddon.sfx.hit.HitSfxService.faceNormal(l, yard, hit.blockPos(), dir));   // VFX-HIT-2 review 8.1-2: the struck face
    }

    /** The existing fly-by crack where a missed round passes within 3 blocks of a player. */
    private static void flyby(ServerLevel l, Vec3 from, Vec3 dir, Vec3 at) {
        double len = from.distanceTo(at);
        for (ServerPlayer p : SoldierPlayers.of(l)) {
            Vec3 r = p.getEyePosition().subtract(from);
            double along = r.dot(dir);
            if (along < 4 || along > len + 2) continue;
            if (r.subtract(dir.scale(along)).lengthSqr() > 9) continue;
            Vec3 c = from.add(dir.scale(along));
            // SFX-HIT-1 card 3.2-9: a supersonic small-calibre pass event; the client plays our crack, or this musket fly-by as fallback
            com.yourname.radaraddon.sfx.hit.HitSfxService.report(l, c, com.yourname.radaraddon.sfx.hit.HitSfxKind.FLYBY_SUPER,
                    com.yourname.radaraddon.sfx.hit.HitSfxMaterial.STEEL, com.yourname.radaraddon.sfx.hit.HitSfxCaliber.SMALL,
                    com.yourname.radaraddon.sfx.hit.HitSfxEvent.ORIGIN_SOLDIER, 40.0, null);
        }
    }

    /** The shoulder SAM's seeker looking at the aircraft: true when it holds that hull (IR capture of the same ship, fresh). */
    static IrCue seek(ServerLevel l, SoldierBody soldier, Vec3 aim, long ship) {
        var s = soldier.mob();
        Vec3 eye = s.getEyePosition();
        Vec3 bore = aim.subtract(eye);
        if (bore.lengthSqr() < 1e-6 || ship <= 0) return null;
        IrRackView view = IrRackSeeker.observe(l, new IrCaptureKey(IrCaptureSession.playerKey(s.getUUID()), SEEKER_RACK), eye, bore, bore,
                IrSeekerSpec.MANPADS, 0L, s.getUUID(), true);
        if (view == null || !view.captured() || view.cue.kind != IrHeatSource.SHIP || view.cue.shipId != ship) return null;
        long age = l.getGameTime() - view.tick;
        return age >= 0 && age <= IrRackSeeker.FRESH_TICKS ? view.cue : null;
    }

    /** Launches one man-portable IR missile at the cued aircraft (as ManpadsLauncherOps.tryFire does for a player). */
    static boolean launch(ServerLevel l, SoldierBody soldier, Vec3 aim, IrCue cue) {
        var s = soldier.mob();
        if (cue == null || !VS2ReflectionHelper.isLiveMinecraftLevel(l)) return false;
        Vec3 eye = s.getEyePosition();
        Vec3 look = aim.subtract(eye);
        if (look.lengthSqr() < 1e-6) return false;
        look = look.normalize();
        Vec3 from = eye.add(look.scale(2.0));
        AbstractArrow arrow = new AntiairmissiletansheEntity(MianbaosModernwarfareModEntities.ANTIAIRMISSILETANSHE.get(), s, l);
        arrow.setOwner(s);
        arrow.setBaseDamage(20.0);
        arrow.setKnockback(5);
        arrow.setSilent(true);
        arrow.setPos(from.x, from.y, from.z);
        arrow.shoot(look.x, look.y, look.z, 2.0F, 0.0F);
        AaLauncherAmmo.tagMissile(arrow, 1);
        arrow.getPersistentData().putBoolean(ManpadsLauncherOps.NBT_MANPADS, true);
        if (soldier.stamp() != 0) arrow.getPersistentData().putLong("CampaignSource", soldier.stamp());
        IrSeekerFlight.cue(arrow, cue);
        if (!l.addFreshEntity(arrow)) return false;
        soldier.fired();   // SOLDIER-4A-S: recoil on the clients
        l.playSound(null, from.x, from.y, from.z, MianbaosModernwarfareModSounds.ROCKET_LAUNCHER.get(), SoundSource.HOSTILE, 2.0F, 0.6F);
        RcwsFireFx.cannonMuzzle(l, eye.add(look.scale(-0.8)), look.scale(-1));
        return true;
    }

    /** Require a real, visible hull voxel. A nearest AABB corner can be empty. */
    static Vec3 visibleHull(ServerLevel l,Vec3 eye,long id,Vec3 fallback,int member){
        var hull=VsPhysics.loadedShipById(l,id);
        if(hull==null)return null;
        var box=VsPhysics.worldBounds(hull);
        var center=box==null?fallback:box.getCenter();
        for(int j=0;j<3;j++){
            if(j>0 && !SoldierPathBudget.ray(l.getGameTime(),1))break;
            Vec3 p=j==0?center:j==1?fallback:center.add(0,((member&1)==0?1:-1)*Math.min(1.4,box==null?.5:box.getYsize()*.22),0);
            Vec3 delta=p.subtract(eye);
            if(delta.lengthSqr()<1)continue;
            var hit=WorldShipRayClip.clipShip(l,id,eye,p.add(delta.normalize().scale(4)));
            if(hit==null || hit.miss() || hit.location()==null)continue;
            return hit.location().add(delta.normalize().scale(.28));
        }
        return null;
    }

    static boolean rocket(ServerLevel l,SoldierBody soldier,Vec3 aim,Vec3 velTick,Random rng,long ship) {
        if(!(soldier.mob() instanceof SoldierMob s) || !VS2ReflectionHelper.isLiveMinecraftLevel(l))return false;
        long now=l.getGameTime();
        int kit=s.kit();
        if(now<s.roundReady || s.isPassenger())return false;
        Vec3 eye=s.getEyePosition(),base=eye.add(0,-.19,0);
        var hull=ship>0?VsPhysics.loadedShipById(l,ship):null;
        if(ship>0){
            if(hull==null)return false;
            var voxel=visibleHull(l,eye,ship,aim,soldier.member());
            if(voxel==null)return false;
            aim=voxel;
        }
        if(base.distanceTo(aim)<SoldierRocket.MIN_RANGE || base.distanceTo(aim)>SoldierRocket.reach(kit)+2)return false;
        Vec3 from=base.add(aim.subtract(base).normalize().scale(.88));
        Vec3 pointVelocity=hull==null?null:VsPhysics.pointVelocity(hull,aim);
        Vec3 v=pointVelocity==null?velTick:pointVelocity.scale(.05);
        if(v==null || !Double.isFinite(v.lengthSqr()))v=Vec3.ZERO;
        var point=SoldierRocket.intercept(new double[]{from.x,from.y,from.z},new double[]{aim.x,aim.y,aim.z},
                new double[]{v.x,v.y,v.z},BreadRpgRules.SPEED);
        Vec3 impact=new Vec3(point[0],point[1],point[2]);
        if(!SoldierSmoke.sees(true,()->OpticalObscurants.transmission(l,from,impact,OpticalChannel.TV)) ||
                soldier.group().friendInLine(soldier,from,impact) ||
                BreadRpgCollision.clipBlocks(l,eye,base,null,false)!=null ||
                BreadRpgCollision.clipBlocks(l,base,from,null,false)!=null)return false;
        double[] d=SoldierShot.scatter(new double[]{from.x,from.y,from.z},point,SoldierRocket.spread(kit),rng);
        Vec3 path=new Vec3(d[0],d[1],d[2]).scale(impact.distanceTo(from));
        var obstacle=WorldShipRayClip.clip(l,from,from.add(path),ship);
        if(obstacle!=null && !obstacle.miss() && obstacle.location().distanceToSqr(from)<path.lengthSqr()-.25)return false;
        AbstractArrow r=new com.yourname.radaraddon.bread.entity.PortableantitankrockettansheEntity(
                MianbaosModernwarfareModEntities.PORTABLEANTITANKROCKETTANSHE.get(),s,l);
        r.setOwner(s);
        r.setPos(from.x,from.y,from.z);
        r.shoot(d[0],d[1],d[2],BreadRpgRules.SPEED,0);
        r.setNoGravity(true);
        r.setSilent(true);
        r.pickup=AbstractArrow.Pickup.DISALLOWED;
        var data=r.getPersistentData();
        data.putDouble(BreadMissileVsSafety.NBT_SPAWN_X,from.x);
        data.putDouble(BreadMissileVsSafety.NBT_SPAWN_Y,from.y);
        data.putDouble(BreadMissileVsSafety.NBT_SPAWN_Z,from.z);
        data.putLong(BreadMissileVsSafety.NBT_LAUNCH_SHIP,0);
        data.putBoolean(BreadMissileVsSafety.NBT_INERTIA,true);
        data.putInt("InfantryAt92",RemoteBattle.armorRound(kit));
        if(s instanceof FriendlySoldier f && !f.onFront() && f.postGroup==null && f.owner()!=null)
            data.putUUID("InfantryOwner92",f.owner());
        data.putLong("InfantryTarget92",ship);
        if(soldier.stamp()!=0)data.putLong("CampaignSource",soldier.stamp());
        if(!l.addFreshEntity(r))return false;
        s.roundReady=now+SoldierRocket.reload(kit);
        if(SoldierMob.DEBUG)com.yourname.radaraddon.RadarAddonMod.LOGGER.info(
                "[InfantryAT] shot={} kit={} ship={} aim={} muzzle={} expected={}",r.getUUID(),kit,ship,aim,from,impact);
        soldier.fired();   // SOLDIER-4A-S: recoil on the clients
        l.playSound(null, from.x, from.y, from.z, MianbaosModernwarfareModSounds.ROCKET_LAUNCHER.get(), SoundSource.HOSTILE, 2.5F, 0.8F);
        Vec3 dir = new Vec3(d[0], d[1], d[2]);
        RcwsFireFx.cannonMuzzle(l, eye.subtract(dir.scale(0.9)), dir.scale(-1));   // backblast
        return true;
    }
}

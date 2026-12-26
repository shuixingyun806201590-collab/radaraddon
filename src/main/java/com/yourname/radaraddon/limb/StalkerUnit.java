package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.soldier.BionicSignals;
import com.yourname.radaraddon.campaign.soldier.FriendlySoldier;
import com.yourname.radaraddon.crew.CrewDrive;
import com.yourname.radaraddon.limb.damage.LimbDamageCore;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Opt-in runtime for one assembled hull. No prefab, spawn list, world ticket or persistent AI ownership. */
final class StalkerUnit {
    private static final int MAX_ACTIVE=64;
    private static final Map<Long,StalkerUnit> ACTIVE=new HashMap<>();
    private static final String[] NAMES={"STALK","STARE","FLANK","ENGAGE","CRIPPLED"};
    private final ResourceKey<Level> dimension;
    private final long id;
    private final boolean friendly;
    private final BlockPos[] parts;
    private final Vec3 localEye;
    private final StalkerSense sense=new StalkerSense();
    private final StalkerBrain brain=new StalkerBrain();
    private final StalkerDrive drive=new StalkerDrive();
    private final StalkerPerception sensor=new StalkerPerception();
    private LimbTentacle arm;
    private StalkerCore owner;
    private StalkerLeap leap;
    private StalkerGuns guns;
    private StalkerGunTargets candidates;
    private UUID pursuing;
    private long started, nextServo, nextScrape, nextSpark;
    private int slams, stalled;
    private double tailRate, rootPitch;
    private int tailSections;
    private boolean lifted;
    private final double[] watchGoal=new double[3];
    private boolean aimed, gripping, struck;

    private StalkerUnit(ServerLevel level,long id,boolean friendly,BlockPos[] parts) {
        this.id=id;
        dimension=level.dimension();
        this.friendly=friendly;
        this.parts=parts;
        localEye=Vec3.atCenterOf(parts[4]).add(0,.65,0);
        sense.team=friendly ? 1 : 0;
    }

    static boolean active(long id) { return ACTIVE.containsKey(id); }

    static boolean locking(long id) {
        var unit=ACTIVE.get(id);
        return unit!=null && unit.leap!=null && unit.leap.locking();
    }

    static String phase(long id) {
        var unit=ACTIVE.get(id);
        return unit==null || unit.leap==null ? "OFF" : unit.leap.phase();
    }

    static boolean offer(ServerLevel level,Vec3 at,UUID sender,UUID target,long expires,boolean friendly) {
        if (ACTIVE.isEmpty() || level==null || at==null || !Double.isFinite(at.lengthSqr())
                || !VsPhysics.isLiveLevel(level) || !BionicSignals.valid(level,sender,target,expires,friendly)) return false;
        long now=level.getGameTime();
        double best=120*120;
        StalkerUnit nearest=null;
        Object hull=null;
        for (var unit:ACTIVE.values()) {
            if (unit.leap==null || !unit.leap.available(now) || unit.friendly!=friendly
                    || !unit.dimension.equals(level.dimension()) || !unit.owner.ready() || unit.pursuing!=null
                    || unit.drive.climbing() || unit.arm==null || !unit.lifted
                    || unit.arm.busy() && unit.arm.task()!=LimbTentacle.TASK_GRIP || unit.sense.lostLegs>1
                    || unit.sense.tailLost || unit.sense.health<StalkerBrain.WOUNDED) continue;
            Object ship=VsPhysics.loadedShipById(level,unit.id);
            if (ship==null || !unit.owner.owns(level,ship) || taken(level,ship,unit.id)) continue;
            Vec3 pos=VsPhysics.worldPos(ship);
            if (pos==null || !Double.isFinite(pos.lengthSqr())) continue;
            double distance=pos.distanceToSqr(at);
            if (distance>best || distance==best && nearest!=null && nearest.id<unit.id) continue;
            best=distance;
            hull=ship;
            nearest=unit;
        }
        return nearest!=null && nearest.leap.lock(level,hull,at,sender,target,expires);
    }

    static boolean authorized(long id,LivingEntity body) {
        var unit=ACTIVE.get(id);
        return unit!=null && unit.owner!=null && unit.candidates!=null && unit.candidates.allowed(body)
                && (unit.arm==null || !body.getUUID().equals(unit.arm.heldId()));
    }

    static boolean bind(ServerLevel level,long id,BlockPos[] parts,StalkerCore owner) {
        if (ACTIVE.size()>=MAX_ACTIVE || ACTIVE.containsKey(id)) return false;
        StalkerUnit unit=new StalkerUnit(level,id,owner.friendly(),parts);
        unit.owner=owner;
        unit.sense.s50=true;
        unit.leap=new StalkerLeap(id,owner.friendly());
        unit.guns=new StalkerGuns(owner.position());
        unit.candidates=new StalkerGunTargets(owner.position());
        if (ExistingBlockEntities.get(level,parts[4]) instanceof LimbBaseBlockEntity tip)
            unit.arm=tip.tentacleControl();
        ACTIVE.put(id,unit);
        return true;
    }

    static void drop(StalkerCore owner,long id) {
        StalkerUnit unit=ACTIVE.get(id);
        if (unit!=null && unit.owner==owner) {
            ACTIVE.remove(id);
            unit.stop();
        }
    }

    static String describe(long id) {
        StalkerUnit old=ACTIVE.get(id);
        if (old==null) return "猎杀蛛未启用";
        return "Stalker " + (old.friendly ? "友方 " : "敌方 ") + NAMES[old.brain.state]
                    + (old.leap==null ? "" : "  "+old.leap.phase())
                    + "  断腿 " + old.sense.lostLegs + "  尾爪 " + (old.sense.tailLost ? "离线"
                    : old.sense.s50 && !old.lifted ? "抬起中" : "正常")
                    + "  完整度 " + Math.round(100*old.sense.health) + "%"
                    + "  目标 " + old.sense.targetId + (old.sense.s50 ? old.tailStatus() : "")
                    + "  暴雨 " + Math.round(100*old.sense.storm)
                    + "%  核霾 " + Math.round(100*old.sense.nukeHaze)+"%";
    }

    /** Format diagnostics on request only. A bound controller alone does not prove a joint is moving. */
    private String tailStatus() {
        if (arm==null) return "  尾爪不可用";
        String kind=sensor.prey instanceof FriendlySoldier ? "友军步兵" : sense.infantry ? "敌军步兵"
                : sense.player ? "玩家" : sense.heavy ? "载具" : "无";
        String action=switch (arm.task()) {
            case LimbTentacle.TASK_GRIP -> arm.crawlShut() ? "抓地承重" : "探抓支点";
            case LimbTentacle.TASK_GRAB -> "追抓";
            case LimbTentacle.TASK_HOLD -> "已抓牢";
            case LimbTentacle.TASK_SLAM -> "砸击";
            case LimbTentacle.TASK_FLING -> "抛掷";
            default -> arm.mode()==LimbTentacle.REST ? "待命" : sense.visible ? "瞄准" : "抬尾巡视";
        };
        int blocked=LimbTentacleClearance.heldLast(parts[4]);
        Vec3 goal=arm.target(), grip=arm.grip();
        String gate=leap.busy() ? leap.phase() : grip==null || !(arm.reach()>0) ? "等待机械臂更新"
                : !lifted ? "抬尾出槽"
                : sense.lostLegs>0 || sense.health<StalkerBrain.WOUNDED ? "受损"
                : sense.supporting ? "支撑优先" : pursuing!=null ? "执行中" : !sense.visible ? "无可见目标"
                : sense.heavy ? "重装绕侧" : sense.covered ? "遮挡" : sense.frontFire ? "避开火线"
                : sense.range>StalkerBrain.strikeRange(sense) ? "未进抓距"
                : brain.recovering(sense.now) ? "重试冷却" : "准备出击";
        return " "+kind+(sense.visible ? " 距离"+Math.round(sense.range) : "")
                +"  抓距"+Math.round(StalkerBrain.strikeRange(sense))+"  "+gate+"  "+action
                +" 根俯仰"+Math.round(rootPitch)+"° "+Math.round(tailRate)+"°/秒"
                +(goal!=null && grip!=null ? " 爪差"+Math.round(grip.distanceTo(goal)*10)/10.0 : "")
                +(blocked>0 ? " 碰撞限位"+blocked : arm.obstructed() ? " 避障中" : "");
    }

    static String command(ServerLevel level,LimbBaseBlockEntity base,String op) {
        if (!VsPhysics.isLiveLevel(level)) return "需要真实服务端世界";
        Object ship=VsPhysics.shipAt(level,base.getBlockPos());
        long id=VsPhysics.shipId(ship);
        if (id<=0) return "请对准 VS 船上的机械肢基座";
        StalkerUnit old=ACTIVE.get(id);
        var core=StalkerCore.bound(id);
        if (core!=null) {
            if ("off".equals(op)) core.setEnabled(false);
            else if (!"status".equals(op)) {
                if ("friendly".equals(op)!=core.friendly()) return "已入库 S50 跟随生成时的 TAOV 阵营";
                core.setEnabled(true);
            }
            return core.status();
        }
        if ("status".equals(op)) {
            if (old==null) return "猎杀蛛未启用";
            return describe(id);
        }
        if ("off".equals(op)) {
            if (old!=null) { ACTIVE.remove(id); old.stop(); }
            return "猎杀蛛自动控制已关闭";
        }
        if (old!=null) return "此船已接管，切换阵营前请先 off";
        if (ACTIVE.size()>=MAX_ACTIVE) return "本服临时调试控制器已满";
        if (taken(level,ship,id)) return "已有驾驶、导航或 AI 正在控制此船";
        var legs=LimbWalk.legs(level,base.getBlockPos());
        var tips=LimbTentacleOps.tentacles(level,base.getBlockPos());
        if (legs.size()!=4 || tips.size()!=1) return "需要四条完整机械腿和一根带爪背触手";
        LimbBaseBlockEntity tail=tips.get(0);
        LimbTentacle arm=tail.tentacleControl();
        if (tail.operator!=null || !tail.legUsable() || arm==null || arm.busy() || arm.mode()!=LimbTentacle.REST)
            return "请先修复并收回尾爪、解除手动控制";
        BlockPos[] parts=new BlockPos[5];
        for (int i=0;i<4;i++) {
            var leg=legs.get(i);
            if (leg.operator!=null || leg.anyOut()) return "机械腿正在编辑或有人操作";
            parts[i]=leg.getBlockPos().immutable();
        }
        LimbCoreWalkers.auto(level,id,legs);
        if (!LimbCoreWalkers.enabled(id)) return "仿生核心未启动，请检查机械腿并执行 /radar_limb core new";
        parts[4]=tail.getBlockPos().immutable();
        boolean friendly="friendly".equals(op);
        var unit=new StalkerUnit(level,id,friendly,parts);
        unit.arm=arm;
        ACTIVE.put(id,unit);
        return "已启用"+(friendly ? "友方" : "敌方")+"猎杀蛛，驾驶接管、离线卸载或重启后解除";
    }

    // A linked helmet can take control even while the seat is empty. Only called on accepted inputs.
    static void takeOver(LimbTentacle claw) {
        if (ACTIVE.isEmpty()) return;
        var it=ACTIVE.values().iterator();
        while (it.hasNext()) {
            var unit=it.next();
            if (unit.arm!=claw) continue;
            it.remove();
            if (unit.owner!=null) unit.owner.manual();
            unit.arm=null; // the player now owns this arm, including any held entity
            unit.stop();
            return;
        }
    }

    static boolean watching(LimbTentacle claw) {
        for (var unit:ACTIVE.values()) if (unit.arm==claw && unit.aimed) return true;
        return false;
    }

    static void tick(MinecraftServer server) {
        if (ACTIVE.isEmpty()) return;
        var it=ACTIVE.values().iterator();
        while (it.hasNext()) {
            var unit=it.next();
            try {
                if (unit.step(server.getLevel(unit.dimension))) continue;
            } catch (RuntimeException ex) {
                RadarAddonMod.LOGGER.error("[stalker] releasing hull {} after controller failure",unit.id,ex);
            }
            it.remove();
            unit.stop();
        }
    }

    static void clear() {
        for (var unit:ACTIVE.values()) unit.stop();
        ACTIVE.clear();
    }

    static boolean taken(ServerLevel level,Object ship,long id) {
        return LimbDrive.drives(id) || LimbCoreWalkers.navigating(id) || LimbCrawl.BY_SHIP.containsKey(id)
                || CrewDrive.intent(id)!=null || CrewDrive.backend().aiCore(level,ship);
    }

    private void stop() {
        if (leap!=null) leap.cancel(0);
        drive.stop();
        if (guns!=null) guns.stop();
        if (arm!=null) {
            if (pursuing!=null && (pursuing.equals(arm.heldId()) || pursuing.equals(arm.grabTarget()))) arm.release();
            else if (aimed && arm.freeGuide() && !arm.busy()) arm.rest();
        }
        arm=null;
    }

    private boolean step(ServerLevel level) {
        if (level==null || !VsPhysics.isLiveLevel(level)) return false;
        Object ship=VsPhysics.loadedShipById(level,id);
        if (ship==null || !VsPhysics.isShipInDimension(level,ship) || owner!=null && !owner.owns(level,ship)) return false;
        if (taken(level,ship,id)) {
            if (owner!=null) owner.manual();
            return false;
        }
        Vec3 origin=VsPhysics.worldPos(ship);
        if (origin==null || !Double.isFinite(origin.lengthSqr())) return false;
        long now=level.getGameTime();
        sense.now=now;
        sense.lostLegs=0;
        sense.health=owner==null ? 1 : owner.health(ship);
        if (sense.health<=0) return false;
        sense.tailLost=true;
        BlockPos base=null;
        LimbBaseBlockEntity tail=null;
        LimbTentacle current=null;
        double angular=0;
        tailRate=rootPitch=0;
        for (int i=0;i<parts.length;i++) {
            BlockPos p=parts[i];
            if (!level.hasChunkAt(p)) return false;
            if (!(ExistingBlockEntities.get(level,p) instanceof LimbBaseBlockEntity b) || !b.assembled()
                    || VsPhysics.shipId(VsPhysics.shipAt(level,p))!=id) {
                if (i<4) sense.lostLegs++;
                continue;
            }
            if (b.anyOut() || b.operator!=null) {
                if (owner!=null) owner.manual();
                return false;
            }
            if (i<4) {
                if (b.leg()==null || !b.legUsable()) { sense.lostLegs++; continue; }
                if (base==null) base=p;
            } else if (b.tentacle() && !b.lance() && b.legUsable()) {
                tail=b;
                tailSections=b.slide.sections;
                current=b.tentacleControl();
                sense.tailLost=current==null;
            }
            // Standalone debug rigs have no TAOV health bar. Keep their weakest joint proxy.
            var damage=b.damage().core();
            if (owner==null && damage.usable()) for (int j=0;j<damage.size();j++)
                sense.health=Math.min(sense.health,damage.hp(j)/LimbDamageCore.FULL);
            var servo=b.servo();
            if (servo!=null) for (int j=0;j<servo.size();j++) {
                double rate=Math.abs(servo.value(j)-servo.value(j,0))*20;
                angular=Math.max(angular,rate);
                if (i==4) {
                    tailRate=Math.max(tailRate,rate);
                    if (j==0) rootPitch=servo.value(j);
                }
            }
        }
        var walker=LimbCoreWalkers.walker(id);
        if (base==null || walker==null) return false;
        if (arm!=null && current!=arm && pursuing!=null) arm.release();
        if (arm!=current) { lifted=false; aimed=false; }
        arm=current;
        // Let normal standby lift the large socket vertically before looking sideways. Measure
        // the real pitch, since a blocked joint must not be released by an elapsed-time guess.
        if (sense.s50 && arm!=null) lifted=StalkerBrain.lifted(lifted,rootPitch);
        sense.reach=arm==null ? 0 : arm.reach();
        if (leap!=null && leap.busy()) {
            leap.tick(level,ship,origin,sense,arm,tail);
            if (leap.busy()) {
                aimed=arm!=null && !arm.busy();
                drive.tick(level,ship,base,origin,null,brain,sense,leap);
                return true;
            }
            if (aimed && arm!=null && !arm.busy()) arm.rest();
            aimed=false;
        }
        sensor.bionic=leap!=null;
        sensor.marked=leap==null ? null : leap.focus(now);
        sensor.tracking=sense.s50 && pursuing!=null && arm!=null ? arm.grabTarget() : null;
        Vec3 eye=VsPhysics.pointToWorld(ship,localEye,false);
        sensor.update(level,ship,eye==null ? origin : eye,friendly,sense);
        sense.missed=false;
        if (pursuing!=null) {
            boolean active=arm!=null && (pursuing.equals(arm.heldId()) || pursuing.equals(arm.grabTarget()));
            if (sense.s50 && active && !gripping && arm.heldId()!=null) started=now;
            if (active && arm.mobSlams()>slams) {
                slams=arm.mobSlams();
                StalkerSounds.play(level,arm.grip(),StalkerSounds.IMPACT,.88f,1);
            }
            if (active && arm.grabTarget()!=null && arm.obstructed()) stalled++;
            else stalled=0;
            if (!active || !(level.getEntity(pursuing) instanceof LivingEntity e)
                    || !StalkerPerception.mayHold(level,ship,friendly,e)
                    || arm.grabTarget()!=null && (sensor.prey!=e || !sense.visible || sense.covered)
                    || StalkerSensorRules.timedOut(sense.s50,arm.grabTarget()!=null,now-started,stalled,LimbTentacle.GRAB_TICKS)
                    || sense.lostLegs>0 || sense.health<StalkerBrain.WOUNDED) {
                if (active) arm.release();
                sense.missed=!gripping;
                pursuing=null;
            }
        }
        sense.busy=pursuing!=null;
        // A borrowed claw supports the walker. Do not brake the legs or promise a strike until it is free.
        boolean borrowed=arm!=null && arm.task()==LimbTentacle.TASK_GRIP;
        sense.supporting=sense.s50 && (drive.climbing() || borrowed
                || walker.planner()!=null && walker.planner().needsGrip());
        if (borrowed || sense.supporting || sense.s50 && !lifted) sense.reach=0;
        brain.tick(sense);
        drive.tick(level,ship,base,origin,sensor.target,brain,sense,leap);
        if (arm!=null) actuate(level,ship,origin,now);
        // Each gun has its own firing arc, irrespective of the claw, locomotion or a missing tail.
        if (guns!=null && sense.health>0) {
            candidates.update(level,ship,origin,friendly,sense,arm==null ? null : arm.heldId(),sensor.marked);
            guns.tick(level,ship,friendly,candidates);
        }
        if (brain.alert) StalkerSounds.play(level,origin,StalkerSounds.ALERT,.74f,1);
        if (brain.charge) StalkerSounds.play(level,origin,StalkerSounds.CHARGE,.86f,1);
        if (now>=nextServo && angular>5) {
            float rate=(float)Math.min(1,angular/240);
            float pitch=.8f+.4f*rate;
            StalkerSounds.play(level,origin,StalkerSounds.SERVO,.19f+.28f*rate,pitch);
            nextServo=now+Math.round(32/pitch);
        }
        if (now>=nextScrape && (drive.climbing() || arm!=null && arm.crawlShut())) {
            StalkerSounds.play(level,arm!=null && arm.crawlShut() ? arm.grip() : origin,StalkerSounds.SCRAPE,.55f,1);
            nextScrape=now+13;
        }
        if (sense.now>=nextSpark && brain.state==StalkerBrain.CRIPPLED) {
            StalkerSounds.play(level,origin,StalkerSounds.SPARK,.52f,.95f);
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK,origin.x,origin.y,origin.z,5,.32,.2,.32,.03);
            nextSpark=now+27;
        }
        return true;
    }

    private void actuate(ServerLevel level,Object ship,Vec3 origin,long now) {
        if (pursuing!=null) {
            if (arm.heldId()!=null) {
                gripping=true;
                if (arm.task()==LimbTentacle.TASK_HOLD && !struck && arm.clawNow()<=.05f) {
                    struck=true;
                    if (brain.fling) arm.fling(null); else arm.slam(null,null);
                } else if (arm.task()==LimbTentacle.TASK_HOLD && struck) {
                    arm.release();
                }
            }
            return;
        }
        if (arm.busy() || sense.s50 && !lifted) return;
        if (sense.supporting) {
            if (aimed && arm.freeGuide()) arm.rest();
            aimed=false;
            return;
        }
        if (brain.grab && sense.visible && !sense.covered && sensor.prey!=null
                && StalkerPerception.mayHold(level,ship,friendly,sensor.prey)) {
            arm.hunt(sensor.prey,friendly);
            pursuing=sensor.prey.getUUID();
            slams=arm.mobSlams();
            started=now;
            stalled=0;
            aimed=gripping=struck=false;
        } else if (brain.guard && !drive.climbing()) {
            arm.aim(origin.add(0,1.4,0),null,90);
            arm.claw(false);
            aimed=true;
        } else if (brain.look && sensor.target!=null && !drive.climbing()) {
            Vec3 dir=sensor.target.subtract(origin).normalize();
            double length=Math.min(sense.range,sense.reach*(brain.feint ? .3 : .62));
            Vec3 goal=origin.add(dir.scale(length)).add(0,brain.feint ? 1.5 : .65,0);
            arm.aim(goal,dir,brain.feint ? 170 : 85);
            arm.claw(true);
            aimed=true;
        } else if (sense.s50 && !sense.visible && !drive.climbing() && arm.freeGuide()
                && arm.reach()>tailSections && !arm.extracting()) {
            // Keep the tip over the rear deck in the actual S50 frame. Stay within the unextended
            // chain and use the normal IK, joint limits, obstruction tests and manual handoff.
            double span=arm.reach()-tailSections;
            double wave=(now/20.0+LimbTentacle.phaseOf(parts[4]))*Math.PI*2*LimbTentacle.WAVE_HZ;
            StalkerBrain.watch(watchGoal,span,wave,LimbTentacle.WAVE_PITCH,LimbTentacle.WAVE_YAW);
            BlockPos p=parts[4];
            Vec3 watch=VsPhysics.pointToWorld(ship,new Vec3(p.getX()+watchGoal[0],p.getY()+watchGoal[1],p.getZ()+watchGoal[2]),false);
            if (watch!=null && Double.isFinite(watch.lengthSqr())) {
                arm.aim(watch,null,85);
                arm.claw(false);
                aimed=true;
            }
        } else if (aimed) {
            arm.rest();
            aimed=false;
        }
    }
}

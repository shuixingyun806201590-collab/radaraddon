package com.yourname.radaraddon.farshell;

import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.campaign.*;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.*;
import java.util.*;
import java.util.concurrent.*;
import java.lang.Math;

final class ShellWorld {
    final ServerLevel level;
    final Map<Long,ShellBody> bodies=new LinkedHashMap<>();
    final Map<Integer,AbstractContraptionEntity> entities=new HashMap<>();
    final Map<String,ShellShape> models=new HashMap<>();
    final Map<ServerPlayer,ShellViewer> viewers=new IdentityHashMap<>();
    final Map<ServerPlayer,Vec3> eyes=new IdentityHashMap<>();
    private static final ThreadPoolExecutor WORK=new ThreadPoolExecutor(1,1,15,TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(6),r->{var t=new Thread(r,"radar-shell-mesh");t.setDaemon(true);t.setPriority(3);return t;});
    static {WORK.allowCoreThreadTimeOut(true);}
    private int nextToken=1;
    private boolean closed;
    int visits;
    private final long[] ids=new long[FarTargets.LIMIT];
    private final org.joml.Vector3d centre=new org.joml.Vector3d();
    private final Set<Integer> linked=new HashSet<>();
    ShellWorld(ServerLevel level){this.level=level;}
    void close(){closed=true;entities.clear();bodies.clear();models.clear();viewers.clear();eyes.clear();}
    private ShellBody body(long id,String kind,int faction){
        ShellBody s=bodies.get(id);
        if(s==null && bodies.size()<FarTargets.LIMIT){
            s=new ShellBody(nextToken++,id,kind,faction);
            bodies.put(id,s);
        }
        return s;
    }
    void drop(long id){
        ShellBody body=bodies.remove(id);
        if(body!=null && body.target!=null)FarTargets.drop(level,id);
    }
    void light(long id,String type,int faction,ShellShape shape,Vec3 pos,Quaternionfc rot,Vec3 speed,int entity,float hp){
        ShellBody s=body(id,type,faction);
        if(s==null)return;
        long now=level.getGameTime();
        if(s.hash!=shape.hash || s.target==null){
            s.revision++;
            s.shape=shape;s.hash=shape.hash;
            s.lost=ShellDamage.get(level).read(id,shape.hash);
            s.flags=shape.flags(s.lost);
            s.target=new FarContact(id,type,faction,pos,rot,speed,shape.sx*.5f,shape.sy*.5f,shape.sz*.5f,now);
            FarTargets.put(level,s.target);
        }
        s.flags=(s.flags&7)|(hp<.5f?8:0);
        if((s.flags&2)!=0)speed=Vec3.ZERO;
        s.center=pos;s.rotation.set(rot).normalize();s.velocity=speed;s.entity=entity;s.seen=now;
        s.target.move(pos,s.rotation,speed,now);
    }
    boolean near(Vec3 pos,double radius){
        for(Vec3 eye:eyes.values())if(eye.distanceToSqr(pos)<=radius*radius)return true;
        return false;
    }
    void tick(){
        long now=level.getGameTime();
        eyes.clear();
        for(var p:level.players()) if (com.yourname.radaraddon.network.VesselChannel.connected(p))
            eyes.put(p,VsPhysics.viewerPosition(p));
        viewers.keySet().removeIf(p->!eyes.containsKey(p));
        if(eyes.isEmpty()){
            if(!bodies.isEmpty())for(long id:List.copyOf(bodies.keySet()))drop(id);
            return;
        }
        if(now%10==0)CampaignFarShells.visit(level);
        if(now%2==0){
            boolean legacyShips=false;
            for (var player:eyes.keySet()) {
                if (!com.yourname.radaraddon.network.VesselChannel.present(player.connection.connection)) {
                    legacyShips=true;
                    break;
                }
            }
            visits=0;linked.clear();
            for(var s:bodies.values())if(s.target!=null&&s.entity>=0)linked.add(s.entity);
            if(legacyShips) for(var eye:eyes.values()){
                var area=net.minecraft.world.phys.AABB.ofSize(eye,5200,5200,5200);
                int count=Math.min(ids.length,VsPhysics.loadedShipsIn(level,area,ids,0));
                for(int index=0;index<count;index++){
                    long id=ids[index];
                    var s=bodies.get(id);
                    if(id<=0||s!=null&&s.seen==now||com.yourname.radaraddon.arena.TaovAiBridge.pooled(id))continue;
                    var pose=VsPhysics.recordedRig(level,id);
                    if(pose==null||!near(pose.pose().point(),2600))continue;
                    if(s==null)s=body(id,"vs",-1);
                    if(s==null)continue;
                    s.seen=now;
                    s.flags=CampaignFarShells.realFlags(level,id);
                    if(!s.building && now>=s.lastProbe && visits<2 && WORK.getQueue().remainingCapacity()>0){
                        Object ship=VsPhysics.loadedShipById(level,id);
                        if(ship!=null){visits++;capture(s,ship,now);}
                    }
                    if(s.local!=null){
                        var p=pose.pose();
                        var o=pose.pivot();var k=pose.scale();
                        centre.set((s.local.x-o.x)*k.x,(s.local.y-o.y)*k.y,(s.local.z-o.z)*k.z);
                        s.rotation.set((float)p.x(),(float)p.y(),(float)p.z(),(float)p.w()).normalize();
                        centre.rotate(new Quaterniond(p.x(),p.y(),p.z(),p.w()));
                        Vec3 point=p.point().add(centre.x,centre.y,centre.z);
                        s.velocity=s.posed&&point.distanceToSqr(s.center)<4096?point.subtract(s.center).scale(.5):Vec3.ZERO;
                        s.center=point;s.posed=true;
                    }
                }
            }
            for(var e:entities.values())if(e.isAlive()&&!linked.contains(e.getId())&&
                    (near(e.position(),2600)||VsPhysics.inShipyard(level,e.position()))) {
                boolean mounted=VsPhysics.inShipyard(level,e.getAnchorVec());
                if (!mounted || legacyShips) dynamic(e,now,mounted);
            }
            for(var i=bodies.values().iterator();i.hasNext();){
                var s=i.next();
                if(now-s.seen>(s.target!=null?30:3)){
                    FarTargets.drop(level,s.id);i.remove();
                }
            }
        }
        for(var e:eyes.entrySet())viewers.computeIfAbsent(e.getKey(),ShellViewer::new).send(this,now,e.getValue());
    }
    private void dynamic(AbstractContraptionEntity e,long now,boolean mounted){
        if(e.getContraption()==null||e.getContraption().getBlocks()==null)return;
        long key=Long.MIN_VALUE|(e.getId()&0xffffffffL);
        ShellBody s=body(key,"create",-1);
        if(s==null)return;
        s.entity=e.getId();s.seen=now;s.shipMounted=mounted;
        if(!s.building && now>=s.lastProbe && visits<3 && WORK.getQueue().remainingCapacity()>0){
            visits++;
            var src=e.getContraption().getBlocks();
            if(src.size()<=ShellMesh.MAX_CELLS){
                Map<BlockPos,BlockState> cells=new HashMap<>();
                src.forEach((p,b)->{if(!b.state().isAir())cells.put(p.immutable(),b.state());});
                submit(s,cells,now);
            }
        }
        if(s.local==null)return;
        Vec3 x=e.applyRotation(new Vec3(1,0,0),1),y=e.applyRotation(new Vec3(0,1,0),1),z=e.applyRotation(new Vec3(0,0,1),1);
        s.rotation.setFromNormalized(new Matrix3d(x.x,x.y,x.z,y.x,y.y,y.z,z.x,z.y,z.z));
        s.posed=true;s.center=e.toGlobalVector(s.local,1);s.velocity=e.getDeltaMovement();
        if(VsPhysics.inShipyard(level,s.center)){
            Object parent=VsPhysics.shipAt(level,BlockPos.containing(s.center));
            if(parent!=null){
                s.center=VsPhysics.pointToWorld(parent,s.center,false);
                s.rotation.premul(new Quaternionf(VsPhysics.rotation(parent)));
                s.velocity=VsPhysics.pointVelocity(parent,s.center).scale(.05);
            }
        }
    }
    private void capture(ShellBody s,Object ship,long now){
        var b=VsPhysics.localBounds(ship);
        if(b==null||!(VsPhysics.shipLevel(level,ship) instanceof ServerLevel yard)){s.lastProbe=now+10;return;}
        if(s.scan==null)s.scan=new ShellScan(ship,b,yard);
        var scan=s.scan;
        int state=scan.step(yard);
        if(state==0)return;
        s.scan=null;
        if(state<0){s.lastProbe=now+40;return;}
        submit(s,scan.cells,now);
    }
    private void submit(ShellBody s,Map<BlockPos,BlockState> cells,long now){
        s.lastProbe=now+100+(s.token%20);
        if(cells.isEmpty())return;
        ShellShape model=ShellShape.of(cells,null,null);
        if(model==null)return;
        if((model.hash|Long.MIN_VALUE)==s.hash){s.local=model.centre();return;}
        s.building=true;
        try{
            WORK.execute(()->{
                ShellMesh ready=null;
                try{ready=ShellMesh.bake(model.sx,model.sy,model.sz,model.xyz,model.colors,new BitSet());}
                catch(RuntimeException ex){com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("Unable to bake proxy for {}",s.id,ex);}
                ShellMesh result=ready;
                level.getServer().execute(()->{
                    if(closed||s!=bodies.get(s.id))return;
                    s.building=false;
                    if(result!=null){s.local=model.centre();s.hash=model.hash|Long.MIN_VALUE;s.mesh=result;}
                });
            });
        }catch(RejectedExecutionException busy){s.building=false;s.lastProbe=now+8;}
    }
}

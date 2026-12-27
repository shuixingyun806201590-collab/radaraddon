package com.yourname.radaraddon.client.director;

import com.google.gson.stream.JsonWriter;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.ai.ground.debris.ThrownTurretEntity;
import com.yourname.radaraddon.client.observer.replay.ReplayBlock;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.director.*;
import com.yourname.radaraddon.limb.damage.LimbDebrisEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import io.netty.buffer.Unpooled;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.IEntityAdditionalSpawnData;
import org.joml.Quaterniond;
import java.io.IOException;
import java.util.*;

import static com.yourname.radaraddon.client.director.DirectorTimeline.*;

/** Client snapshots stay independent of both the live level and the disk writer. */
final class CaptureBodies {
    private final Map<UUID,DirectorBody> captured=new LinkedHashMap<>();
    private final Map<UUID,Entity> near=new LinkedHashMap<>();
    private final Set<UUID> rejected=new HashSet<>();
    private final Map<net.minecraft.world.level.block.state.BlockState,String> palette=new IdentityHashMap<>();
    private int cells,bytes,poses,events,drops;
    private long skinBytes;
    private boolean local;
    private NativeRig rig;
    private int coalesced, held;
    private final LinkedHashMap<NativeMoment,List<NativeBreak>> pending=new LinkedHashMap<>();
    private int waiting;

    void advance() {
        if (!local) return;
        NativeRig next=NativeBreaks.nextRig();
        if(next!=null) rig=next;
        else if(rig!=null) held++;
    }
    NativeHull hull(long id) { return rig==null ? null : rig.hulls().get(id); }

    void start(DirectorScene scene) {
        var server=Minecraft.getInstance().getSingleplayerServer();
        local=server!=null && scene.level.dimension()==net.minecraft.world.level.Level.OVERWORLD;
        if (local) NativeBreaks.start(server);
    }

    void join(Entity e) {
        if ((e instanceof AbstractContraptionEntity || e instanceof ThrownTurretEntity || e instanceof LimbDebrisEntity)
                && near.size()<MAX_BODIES*2 && !rejected.contains(e.getUUID())) near.put(e.getUUID(),e);
    }

    void sample(DirectorScene s) {
        if (s.tick%20==0) {
            int n=0;
            for(Entity e:s.level.entitiesForRendering()) {
                if (++n>2048) break;
                join(e);
                s.observeSoldier(e);
            }
        }
        for (var it=near.entrySet().iterator();it.hasNext();) {
            var entry=it.next();
            Entity e=entry.getValue();
            UUID uuid=entry.getKey();
            if(e.isRemoved() || e.level()!=s.level) {it.remove();continue;}
            if(poses>=MAX_POSES){drops++;break;}
            var body=captured.get(uuid);
            if (e instanceof AbstractContraptionEntity part) {
                BlockPos key=part instanceof CranePartEntity crane ? crane.owner() : part.blockPosition();
                if (key==null || part.getContraption()==null) continue;
                var hull=VsPhysics.clientShipAt(s.level,key);
                if (hull==null || !s.tracks(hull.getId())) continue;
                if(body==null) body=mount(part,hull.getId(),key);
            } else {
                if(e.position().distanceToSqr(s.center)>256*256) continue;
                if(body==null) {
                    if (e instanceof ThrownTurretEntity t && t.snapshot()==null ||
                            e instanceof LimbDebrisEntity d && d.states().isEmpty()) continue;
                    body=debris(e);
                    if (body!=null && !local) {
                        // Remote clients know exactly which debris arrived, but not the killer.
                        String kind=e instanceof LimbDebrisEntity?"PART_DETACH":body.smoke>0?"COOKOFF":"TURRET_EJECT";
                        record(s,s.tick,new NativeBreak(kind,0,s.level.getGameTime(),e.getX(),e.getY(),e.getZ(),
                                "observed_spawn",uuid.toString()));
                    }
                }
            }
            if (body==null) {
                drops++; it.remove();
                if(rejected.size()<MAX_BODIES*2) rejected.add(uuid);
                continue;
            }
            if(body.size()==0) {
                captured.put(uuid,body);
                if(local && e instanceof CranePartEntity) NativeBreaks.follow(uuid,body.ship);
            }
            if(e instanceof CranePartEntity crane) {
                NativePose joint=rig==null?null:rig.joints().get(uuid);
                if(joint!=null) body.sample(s.tick,joint.point(),new Quaterniond(joint.x(),joint.y(),joint.z(),joint.w()));
                else {
                    double[] q=crane.rotation();
                    body.sample(s.tick,e.position().add(.5,.5,.5),new Quaterniond(q[1],q[2],q[3],q[0]));
                }
            } else if(e instanceof AbstractContraptionEntity part) {
                Vec3 center=part.toGlobalVector(new Vec3(.5,.5,.5),1);
                Vec3 x=part.applyRotation(new Vec3(1,0,0),1), y=part.applyRotation(new Vec3(0,1,0),1),
                        z=part.applyRotation(new Vec3(0,0,1),1);
                body.sample(s.tick,center,new Quaterniond().setFromNormalized(new org.joml.Matrix3d(
                        x.x,x.y,x.z,y.x,y.y,y.z,z.x,z.y,z.z)));
            } else if(e instanceof ThrownTurretEntity t) {
                float[] q=t.renderQuaternion(1);
                body.sample(s.tick,e.position(),new Quaterniond(q[1],q[2],q[3],q[0]));
            } else body.sample(s.tick,e.position(),new Quaterniond(((LimbDebrisEntity)e).rotation(1)));
            poses++;
        }
        drain(s,false);
    }

    private DirectorBody mount(AbstractContraptionEntity e,long ship,BlockPos key) {
        var map=e.getContraption().getBlocks();
        if(captured.size()>=MAX_BODIES || map.isEmpty() || map.size()>4096 || cells+map.size()>MAX_CELLS) return null;
        List<ReplayBlock> blocks=new ArrayList<>(map.size());
        for (var row:map.entrySet()) {
            BlockPos p=row.getKey();
            String state=palette.computeIfAbsent(row.getValue().state(),s->NbtUtils.writeBlockState(s).toString());
            if(state.length()>1024 || Math.max(Math.abs(p.getX()),Math.max(Math.abs(p.getY()),Math.abs(p.getZ())))>4096)
                return null;
            var skin=DirectorSkins.capture(e.getContraption(),p);
            skinBytes+=com.yourname.radaraddon.observer.ReplayMaterialCapture.retainedBytes(skin);
            if(skinBytes>DirectorSkins.LIMIT)return null;
            blocks.add(new ReplayBlock(p.getX(),p.getY(),p.getZ(),state,skin));
        }
        cells+=blocks.size();
        return new DirectorBody(e.getStringUUID(),e instanceof CranePartEntity?"joint":"mount",
                ship,key.asLong(),blocks,new byte[0],0);
    }

    private DirectorBody debris(Entity e) {
        if (captured.size()>=MAX_BODIES || bytes>=MAX_BYTES) return null;
        var buf=new FriendlyByteBuf(Unpooled.buffer(256,1048576));
        try {
            ((IEntityAdditionalSpawnData)e).writeSpawnData(buf);
            int length=buf.readableBytes();
            if(bytes+length>MAX_BYTES) return null;
            byte[] data=new byte[length];
            buf.readBytes(data);
            bytes+=length;
            int smoke=e instanceof ThrownTurretEntity t ? (int)Math.max(0,Math.min(6000,
                    t.hullSmokeUntil()-e.level().getGameTime())):0;
            return new DirectorBody(e.getStringUUID(),e instanceof ThrownTurretEntity?"wreck":"limb",0,
                    0,List.of(),data,smoke);
        } catch(IndexOutOfBoundsException tooLarge) { return null; }
        finally {buf.release();}
    }
    private void record(DirectorScene s,int tick,NativeBreak event) {
        if(events>=DirectorLife.LIMIT || !s.writer.event(DirectorLife.event(tick,event))) drops++;
        else events++;
    }
    private void drain(DirectorScene s,boolean stop) {
        if(!local) return;
        for(int n=0;n<2048;n++) {
            NativeBreak e=NativeBreaks.poll(rig==null ? Long.MAX_VALUE : rig.tick());
            if(e==null) break;
            if(s.center.distanceToSqr(e.x(),e.y(),e.z())>256*256) continue;
            if(waiting>=2048) { drops++; continue; }
            var key=new NativeMoment(s.tick,e.tick(),e.ship());
            pending.computeIfAbsent(key,k->new ArrayList<>()).add(e);
            waiting++;
        }
        // Client entity insertion and the rig stream run on different clocks. Match the entire
        // destruction burst to the first real debris pose, retaining the original server tick.
        for(var it=pending.entrySet().iterator();it.hasNext();) {
            var row=it.next();
            int tick=row.getKey().take();
            if(!stop && tick>s.tick-12) break;
            int first=Integer.MAX_VALUE;
            for(var event:row.getValue()) {
                if(event.entity().isEmpty()) continue;
                var body=captured.get(UUID.fromString(event.entity()));
                if(body!=null && !body.assembly() && Math.abs(body.first()-tick)<=12)
                    first=Math.min(first,body.first());
            }
            for(var event:row.getValue()) record(s,first==Integer.MAX_VALUE?tick:first,event);
            waiting-=row.getValue().size();
            it.remove();
        }
    }
    void stop(DirectorScene s) {
        if(local) {
            drain(s,true);
            rig=null;
            coalesced=NativeBreaks.coalesced();
            drops+=NativeBreaks.dropped();
            NativeBreaks.stop();
        }
        near.clear();palette.clear();rejected.clear();
    }
    void write(JsonWriter out) throws IOException {
        out.name("rigCoalesced").value(coalesced).name("rigHeld").value(held);
        out.name("nativeDrops").value(drops).name("nativeBodies").beginArray();
        for (var body:captured.values()) if(body.size()>0)body.write(out);
        out.endArray();
    }
}

record NativeMoment(int take,long server,long ship) {}

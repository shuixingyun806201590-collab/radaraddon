package com.yourname.radaraddon.server;

import com.yourname.radaraddon.campaign.soldier.*;
import com.yourname.radaraddon.network.SoldierSnapshot;
import it.unimi.dsi.fastutil.ints.IntHeapPriorityQueue;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** One bounded nearest-first selection across live and parked members. Never requests terrain. */
final class SoldierLodBatch {
    private final Vec3 eye;
    private final BlockPos origin;
    private final int range;
    private IntHeapPriorityQueue heap;
    private double[] ranks;
    private int[] ids;
    private byte[] kinds;
    private long[] samples;

    SoldierLodBatch(Vec3 eye,int range){
        this.eye=eye;
        this.range=range;
        origin=BlockPos.containing(eye);
    }

    boolean isEmpty(){return heap==null;}

    void live(int id,double x,double y,double z,float yaw,int kind,int side,int outfit,int pose,boolean fired,boolean tracked){
        double d2=eye.distanceToSqr(x,y,z);
        if(d2<48*48 || d2>range*range)return;
        // If the roster fills, retain members that do not already have a drawable live model first.
        double rank=tracked && SoldierLod.drawn(d2)?d2+range*range+1:d2;
        add(id,x,y,z,yaw,kind,side,outfit,pose,fired,rank);
    }

    void remote(ServerLevel level,CompoundTag row){
        double cx=row.getDouble("x"),cy=row.getDouble("y"),cz=row.getDouble("z");
        if(Math.abs(cx-eye.x)>range+24 || Math.abs(cz-eye.z)>range+24)return;
        int side=row.hasUUID("owner")?SoldierSide.FRIENDLY:SoldierSide.ENEMY;
        boolean firing=row.getBoolean("firing75");
        double dx=row.getDouble("gx")-cx,dz=row.getDouble("gz")-cz;
        boolean moving=row.contains("gx") && row.contains("gz") && dx*dx+dz*dz>1;
        float heading=(float)Math.toDegrees(Math.atan2(-dx,dz));
        var team=row.getList("people",Tag.TAG_COMPOUND);
        for(int i=0;i<team.size();i++){
            var member=team.getCompound(i);
            if(!member.hasUUID("UUID") || member.contains("Health") && member.getFloat("Health")<=0)continue;
            int index=member.contains("index74")?member.getInt("index74"):i;
            double x=cx+offset(member,"dx92",((index+1)/2)*(index%2==0?1.5:-1.5));
            double z=cz+offset(member,"dz92",index%3);
            if((x-eye.x)*(x-eye.x)+(z-eye.z)*(z-eye.z)>range*range)continue;
            var uuid=member.getUUID("UUID");
            double y=cy;
            if(level!=null){
                if(level.getEntity(uuid)!=null)continue;
                int bx=(int)Math.floor(x),bz=(int)Math.floor(z);
                var chunk=level.getChunkSource().getChunkNow(bx>>4,bz>>4);
                if(chunk!=null){
                    int feet=chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,bx&15,bz&15)+1;
                    if(Math.abs(feet-cy)<=4)y=feet;
                }
            }
            double d2=eye.distanceToSqr(x,y,z);
            if(d2>range*range)continue;
            int pose=member.getInt("poseLod");
            if(firing && !SoldierPose.flat(pose) && !SoldierPose.crouching(pose))pose=SoldierPose.AIM;
            float yaw=moving?heading:member.getList("Rotation",Tag.TAG_FLOAT).getFloat(0);
            int outfit=SoldierOutfit.valid(SoldierOutfit.find(member.getString("InfantryOutfit")));
            add(SoldierSnapshot.virtualId(uuid),x,y,z,yaw,member.getInt("role74"),side,outfit,pose,firing,d2);
        }
    }

    private static double offset(CompoundTag member,String key,double fallback){
        return Math.max(-24,Math.min(24,member.contains(key)?member.getDouble(key):fallback));
    }

    private void add(int id,double x,double y,double z,float yaw,int kind,int side,int outfit,int pose,boolean fired,double rank){
        if(!Double.isFinite(rank))return;
        int limit=SoldierSnapshot.LIMIT;
        if(heap==null){
            ranks=new double[limit];ids=new int[limit];samples=new long[limit];kinds=new byte[limit];
            heap=new IntHeapPriorityQueue(limit,(a,b)->{
                int byRange=Double.compare(ranks[b],ranks[a]);
                return byRange==0?Integer.compare(ids[b],ids[a]):byRange;
            });
        }
        boolean full=heap.size()==limit;
        int i=full?heap.firstInt():heap.size();
        if(full && (rank>ranks[i] || rank==ranks[i] && id>=ids[i]))return;
        int stance=SoldierPose.flat(pose)?2:SoldierPose.crouching(pose)?1:pose==SoldierPose.AIM?3:0;
        int flags=(side&1) | (outfit&15)<<1 | stance<<5 | (fired?128:0);
        ranks[i]=rank;
        ids[i]=id;
        kinds[i]=(byte)SoldierKind.clamp(kind);
        samples[i]=SoldierSnapshot.pack(x-origin.getX(),y-origin.getY(),z-origin.getZ(),yaw,flags);
        if(full)heap.changed();else heap.enqueue(i);
    }

    SoldierSnapshot snapshot(ResourceLocation world){
        int n=isEmpty()?0:heap.size();
        return new SoldierSnapshot(world,origin.getX(),origin.getY(),origin.getZ(),
                n==0?new int[0]:Arrays.copyOf(ids,n),n==0?new long[0]:Arrays.copyOf(samples,n),
                n==0?new byte[0]:Arrays.copyOf(kinds,n));
    }
}

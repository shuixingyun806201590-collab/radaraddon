package com.yourname.radaraddon.server;

import com.yourname.radaraddon.campaign.soldier.*;
import com.yourname.radaraddon.network.SoldierSnapshot;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;
import static org.junit.Assert.*;

public class SoldierLodBatchTest {
    private static final ResourceLocation WORLD=new ResourceLocation("test","field");
    private static final UUID MEMBER=new UUID(35,90);

    private static CompoundTag row(double x,double dx){
        var r=new CompoundTag();
        r.putDouble("x",x);r.putDouble("gx",x+20);r.putDouble("gz",0);
        r.putBoolean("firing75",true);
        var members=new ListTag();
        var m=new CompoundTag();
        m.putUUID("UUID",MEMBER);m.putInt("role74",SoldierKind.LMG);
        m.putInt("poseLod",SoldierPose.PRONE);m.putString("InfantryOutfit",SoldierOutfit.name(5));
        m.putDouble("dx92",dx);m.putDouble("dz92",0);
        members.add(m);r.put("people",members);
        return r;
    }

    @Test public void virtualOnlyMembersKeepAppearancePoseAndIdentity(){
        var row=row(20,2.125);
        var person=row.getList("people",10).getCompound(0);
        person.putDouble("dz92",-3.5);
        var batch=new SoldierLodBatch(Vec3.ZERO,512);
        batch.remote(null,row);
        var packet=batch.snapshot(WORLD);
        assertEquals(1,packet.ids().length);
        assertTrue(packet.ids()[0]<0);
        assertEquals(SoldierSnapshot.virtualId(MEMBER),packet.ids()[0]);
        assertEquals(SoldierKind.LMG,packet.kinds()[0]);
        long s=packet.samples()[0];
        assertEquals(22.125,SoldierSnapshot.offset(s,0),.0001);
        assertEquals(-3.5,SoldierSnapshot.offset(s,2),.0001);
        assertEquals(-90,SoldierSnapshot.yaw(s),.001);
        assertEquals(128|2<<5|5<<1|SoldierSide.ENEMY,s>>>56);
        row.putUUID("owner",new UUID(1,2));
        row.putDouble("x",350);row.putBoolean("firing75",false);
        person.putInt("poseLod",SoldierPose.CROUCH);
        person.putInt("index74",3);
        batch=new SoldierLodBatch(Vec3.ZERO,512);
        batch.remote(null,row);
        var moved=batch.snapshot(WORLD);
        assertEquals(packet.ids()[0],moved.ids()[0]);
        assertEquals(1<<5|5<<1|SoldierSide.FRIENDLY,moved.samples()[0]>>>56);
    }

    @Test public void exactOuterRangeUsesIndividualPositionNotLeader(){
        for(int range:new int[]{512,640}){
            var batch=new SoldierLodBatch(Vec3.ZERO,range);
            batch.remote(null,row(range-2,2.125));
            assertTrue(batch.isEmpty());
            batch.remote(null,row(range+2,-2));
            assertEquals(1,batch.snapshot(WORLD).ids().length);
        }
    }

    @Test public void prefetchAndOverflowPrioritizeUndrawnMembers(){
        var batch=new SoldierLodBatch(Vec3.ZERO,512);
        batch.live(1,47.9,0,0,0,0,0,0,0,false,true);
        assertTrue(batch.isEmpty());
        int id=2;
        for(int x:new int[]{48,80,95,150,350,450,512,513})
            batch.live(id++,x,0,0,0,0,0,0,0,false,true);
        assertEquals(7,batch.snapshot(WORLD).ids().length);
        for(int i=0;i<600;i++)batch.live(id++,65,0,0,0,0,0,0,0,false,true);
        batch.remote(null,row(506,0));
        var result=batch.snapshot(WORLD);
        assertEquals(512,result.ids().length);
        assertTrue(java.util.Arrays.stream(result.ids()).anyMatch(x->x==SoldierSnapshot.virtualId(MEMBER)));
        assertTrue(java.util.Arrays.stream(result.ids()).anyMatch(x->x==7));
        assertTrue(java.util.Arrays.stream(result.ids()).anyMatch(x->x==8));
    }
}

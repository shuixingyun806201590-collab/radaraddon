package com.yourname.radaraddon.turret;

import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;
import static org.junit.Assert.*;

public class PitchLifecycleTest {
    private PitchGroup group() {
        return new PitchGroup("A",false,Set.of(BlockPos.ZERO),new Vec3(1,.5,0),-10,85,Direction.NORTH);
    }

    @Test public void speedLimitsAndPacket() {
        assertEquals(0,PitchGroup.yawSpeed(Float.NaN),0);
        assertEquals(120,PitchGroup.yawSpeed(240),0);
        assertEquals(5,PitchGroup.yawSpeed(1),0);
        assertEquals(40,PitchGroup.pitchSpeed(0),0);
        assertEquals(90,PitchGroup.pitchSpeed(120),0);
        var request=new GroupSavePacket(123,"A",false,-10,85,0,1,0,false,120,90);
        var bytes=new FriendlyByteBuf(Unpooled.buffer());
        try {
            GroupSavePacket.encode(request,bytes);
            assertEquals(request,GroupSavePacket.decode(bytes));
            assertEquals(0,bytes.readableBytes());
        }finally{bytes.release();}
    }

    @Test public void childIdAndRatePersist() {
        var g=group();
        g.partId=UUID.randomUUID();
        g.slewDps=60;
        assertTrue(g.slew(80));
        assertEquals(3,g.angle,0);
        var tag=new CompoundTag();
        tag.put("PitchGroups",PitchGroup.save(List.of(g),true));
        var saved=PitchGroup.read(tag,Rotation.NONE).get(0);
        assertEquals(g.partId,saved.partId);
        assertEquals(g.angle,saved.angle(0),0);
        assertEquals(60,saved.slewDps,0);
        tag.getList("PitchGroups",10).getCompound(0).remove("SlewDps");
        assertEquals(40,PitchGroup.read(tag,Rotation.NONE).get(0).slewDps,0);
        tag.put("PitchGroups",PitchGroup.save(List.of(g),false));
        assertNull(PitchGroup.read(tag,Rotation.NONE).get(0).partId);
    }

    @Test public void packetInterpolationKeepsAxisAndNoRewind(){
        var g=group();
        g.angle=12;
        g.receive(group());
        for(int i=0;i<3;i++){
            g.advance();
            assertEquals(4*i+2,g.angle(.5f),1e-5);
            assertEquals(g.pivot,g.turn(g.pivot,.5f));
            assertEquals(Math.sin(Math.toRadians(4*i+2)),g.turn(g.pivot.add(0,0,-1),.5f).y-g.pivot.y,1e-6);
        }
        g.advance();
        assertEquals(12,g.angle(.5f),0);
    }
}

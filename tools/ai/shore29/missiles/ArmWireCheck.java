package com.yourname.radaraddon.client.hmd;

import com.yourname.radaraddon.network.ArmSeekerHudPacket;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import java.util.Arrays;

public final class ArmWireCheck {
    private static void require(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args) {
        var seat=new BlockPos(-400,90,710);
        var rack=new BlockPos(-401,90,710);
        int cases=0;
        for(int state=0;state<4;state++)for(int id:new int[]{0,12345})for(int n:new int[]{0,1,16})
            for(int flags=0;flags<=31;flags++) {
                byte[] kinds=new byte[n];
                float[] dirs=new float[n*3];
                Arrays.fill(kinds,(byte)129);
                Arrays.fill(dirs,0.35f);
                var p=new ArmSeekerHudPacket(rack,0,1,0,dirs,kinds,state,2,1,0,0,seat,id,240,flags);
                var buf=new FriendlyByteBuf(Unpooled.buffer());
                ArmSeekerHudPacket.encode(p,buf);
                var q=ArmSeekerHudPacket.decode(buf);
                require(buf.readableBytes()==0 && q.state==state && q.flight==id && q.flags==flags && q.remaining==240);
                require(q.seat.equals(seat) && q.rack.equals(rack) && q.lx==1 && q.ay==1);
                require(Arrays.equals(q.dirs,dirs)&&Arrays.equals(q.kinds,kinds));
                if(state==2&&flags==1)require("MEM 11s OFF".equals(ArmSeekerClient.status(q,20)));
                if(state==1&&flags==4)require("RE-LOCK".equals(ArmSeekerClient.status(q,0)));
                buf.release();cases++;
            }
        System.out.println("PASS ARM HUD wire, timer, relock "+cases);
    }
}

package com.yourname.radaraddon.testflight.craft;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import static com.yourname.radaraddon.testflight.craft.FlightEngineAudio.*;

public final class FlightEngineAudioTest {
    public static void main(String[] args) {
        if (edge(false,true,0,false)!=START || edge(false,true,200,false)!=HOLD
                || edge(true,false,178,false)!=STOP || edge(false,false,123,false)!=HOLD
                || edge(true,true,20,false)!=HOLD || edge(true,true,200,true)!=RELEASE)
            throw new AssertionError("unexpected ignition / shutdown");
        var dimension=new ResourceLocation("minecraft","overworld");
        var anchor=new Vec3(-18000000.5,73.5,5100000.25);
        var b=new FriendlyByteBuf(Unpooled.buffer());
        int checks=0;
        try {
            for (int kind=JET;kind<=ROTOR;kind++) for (int phase=0;phase<=200;phase++)
                for (int e=HOLD;e<=RELEASE;e++) {
                    var p=new FlightEngineAudio(dimension,4288100001L,anchor,kind,phase%2==0,phase,phase/200f,e);
                    b.clear();
                    encode(p,b);
                    var q=decode(b);
                    if (b.isReadable() || !dimension.equals(q.dimension()) || p.ship()!=q.ship()
                            || !anchor.equals(q.anchor()) || kind!=q.kind() || p.on()!=q.on()
                            || phase!=q.phase() || e!=q.edge() || Math.abs(q.throttle()-p.throttle())>.002)
                        throw new AssertionError(q);
                    checks++;
                }
        } finally { b.release(); }
        System.out.println("FlightEngineAudioTest PASS "+checks+" packets, cold edges, cruise resume, shutdown, detach");
    }
}

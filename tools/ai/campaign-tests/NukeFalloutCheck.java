package com.yourname.radaraddon.client;

import com.yourname.radaraddon.campaign.FalloutZone;
import com.yourname.radaraddon.campaign.NukeFalloutPacket;
import com.yourname.radaraddon.campaign.NukeRules;
import io.netty.buffer.Unpooled;
import java.util.Collections;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;

/** Run against the mapped JAR or main classes, outside Minecraft. */
public final class NukeFalloutCheck {
    private static int tests;
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
        tests++;
    }
    private static void roundtrip(NukeFalloutPacket packet) {
        var b=new FriendlyByteBuf(Unpooled.buffer());
        try {
            NukeFalloutPacket.encode(packet,b);
            check(b.readableBytes()<3000,"unbounded packet");
            check(packet.equals(NukeFalloutPacket.decode(b)) && !b.isReadable(),"packet roundtrip");
        } finally { b.release(); }
    }
    public static void main(String[] args) {
        var full=new FalloutZone(-125.5,3.5,600,216000);
        var town=new FalloutZone(-680,0,140,150);
        var copy=new FalloutZone(-125.5,3.5,600,215980);
        var fade=new FalloutZone(-125.5,3.5,600,6000);
        roundtrip(NukeFalloutPacket.CLEAR);
        roundtrip(new NukeFalloutPacket(List.of(full),List.of(town)));
        roundtrip(new NukeFalloutPacket(Collections.nCopies(32,full),Collections.nCopies(64,town)));
        var bad=new FriendlyByteBuf(Unpooled.buffer());
        try {
            for(int count : new int[]{-1,33,1000000}) {
                bad.clear();bad.writeVarInt(count);
                try { NukeFalloutPacket.decode(bad); throw new AssertionError("accepted count"); }
                catch (IllegalArgumentException expected) { tests++; }
            }
            for (double r : new double[]{0,-1,Double.NaN,Double.POSITIVE_INFINITY,5000}) {
                bad.clear();bad.writeVarInt(1);bad.writeDouble(1).writeDouble(1).writeDouble(r);
                bad.writeVarInt(123);bad.writeVarInt(0);
                try { NukeFalloutPacket.decode(bad); throw new AssertionError("accepted radius"); }
                catch (IllegalArgumentException expected) { tests++; }
            }
        } finally { bad.release(); }

        int rgb=0xaf55bd32;
        check(FalloutTint.tint(rgb,0,-126,3)==rgb,"no area");
        var empty=FalloutTint.publish(List.of(full));
        check(!FalloutTint.sameMesh(empty,FalloutTint.current),"first hit");
        check(FalloutTint.tint(rgb,0,474,3)==rgb,"rim");
        int grass=FalloutTint.tint(rgb,0,-126,3);
        int leaf=FalloutTint.tint(rgb,1,-126,3);
        int water=FalloutTint.tint(0x773f76e4,2,-126,3);
        check((grass>>>24)==0xaf && (water>>>24)==0x77,"alpha");
        check((grass&0xffffff)==0x60492f && (leaf&0xffffff)==0x483a2c && (water&0xffffff)==0x4c4a2c,"centre RGB");
        double prev=1;
        for (int i=0;i<=600;i++) {
            double s=full.strength(full.x()+i,full.z());
            check(s>=0 && s<=prev,"smooth radial curve");
            prev=s;
        }
        check(prev==0 && !full.contains(474.5,3.5),"exact border");
        check(NukeRules.phase(144001)==1 && NukeRules.phase(144000)==2 && NukeRules.phase(1)==2
                && NukeRules.phase(0)==0,"phase endpoints");
        prev=0;
        for (int i=0;i<=12000;i+=20) {
            double s=NukeRules.decay(i);
            check(s>=prev && s<=1 && s-prev<.003,"continuous fade");
            prev=s;
        }
        var old=FalloutTint.publish(List.of(copy));
        check(FalloutTint.sameMesh(old,FalloutTint.current),"stable heartbeat");
        old=FalloutTint.publish(List.of(fade));
        check(!FalloutTint.sameMesh(old,FalloutTint.current),"decay invalidates mesh");
        check(FalloutTint.strength(FalloutTint.current,-125.5,3.5)==.5,"half fade");
        FalloutTint.publish(List.of(full,fade));
        check(FalloutTint.tint(rgb,0,-126,3)==grass,"overlap does not stack");
        old=FalloutTint.publish(List.of());
        check(!FalloutTint.sameMesh(old,FalloutTint.current) && FalloutTint.tint(rgb,0,-126,3)==rgb,"restore");
        System.out.println("NukeFalloutCheck OK "+tests);
    }
}

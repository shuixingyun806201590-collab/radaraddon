package com.yourname.radaraddon.network;

import com.yourname.radaraddon.vessel.*;
import static com.yourname.radaraddon.vessel.VesselCells.*;
import java.util.*;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import net.minecraft.network.FriendlyByteBuf;
import io.netty.buffer.Unpooled;

public final class VesselChecks {
    static int count;
    static void check(boolean ok,String msg) {
        if(!ok) throw new AssertionError(msg);
        count++;
    }
    static VesselCells cells(int... keys) {
        var c=new VesselCells(keys,new int[keys.length],new byte[keys.length]);
        Arrays.fill(c.materials(),0x777777);
        return c;
    }
    static int area(VesselMesh mesh) {
        int area=0;
        for(int i=2;i<mesh.faces().length;i+=4) area+=(mesh.faces()[i]>>>16)*(mesh.faces()[i]&65535);
        return area;
    }
    static void surface(VesselCells cells,VesselLight l) {
        double best=1e9;
        for(int k:cells.positions()) {
            double x=Math.abs(l.x()-axis(k,0)-.5),y=Math.abs(l.y()-axis(k,1)-.5),z=Math.abs(l.z()-axis(k,2)-.5);
            double a=Math.max(0,x-.5),b=Math.max(0,y-.5),c=Math.max(0,z-.5);
            double outside=Math.sqrt(a*a+b*b+c*c);
            best=Math.min(best,outside>0?outside:.5-Math.max(x,Math.max(y,z)));
        }
        check(best<=.6,"detached "+l);
    }
    public static void main(String[] args) {
        var box=cells(new int[16*8*4]);
        int i=0;
        for(int x=0;x<16;x++)for(int y=0;y<8;y++)for(int z=0;z<4;z++)box.positions()[i++]=key(x,y,z);
        var mesh=VesselMesh.bake(box,1);
        check(mesh.count()==6,"six quads");
        check(area(mesh)==448,"exposed area");
        var pair=cells(0,1);
        pair.materials()[1]=1;
        check(VesselMesh.bake(pair,1).count()==10,"material seam");
        check(area(VesselMesh.bake(cells(key(1023,0,0),key(0,1,0)),1))==12,"no key wrapping");
        for(int a=0;a<3;a++) for(int step:new int[]{2,4}) {
            var wing=cells(new int[65]);
            for(int j=0;j<64;j++) wing.positions()[j]=key(1,1,1)+j*DELTA[a];
            wing.positions()[64]=key(0,0,0);
            wing.materials()[0]=DETAIL|0x2244ff;
            var votes=VesselMesh.vote(wing,step);
            check(votes.get(0)==(DETAIL|0x2244ff),"priority");
            for(int j=0;j<=64/step;j++) check(votes.containsKey(j*DELTA[a]),"gap in thin part");
        }
        check(edge(7<<24,1,1)==.1875f && edge(10<<24,1,0)==.8125f,"panel orientation");
        var lamps=cells(key(1,2,0),key(2,2,0),key(0,3,0),key(4,0,7),key(8,5,0));
        lamps.effects()[0]=5; lamps.effects()[1]=15; lamps.effects()[3]=6<<4;
        var result=VesselLights.extract(lamps);
        check(!result.colored()&&result.lamps().size()==2,"cluster and exhaust");
        for(var l:result.lamps()) {
            surface(lamps,l);
            if(l.type()==0)check(l.x()==2.25f&&l.y()==2.5f,"weighted centre");
            if(l.type()==4)check(Math.abs(l.z()-8.4f)<.001,"nozzle");
        }
        for(var l:result.candidates()) surface(lamps,l);
        lamps.materials()[0]=0xff1111;
        check(VesselLights.extract(lamps).colored(),"real navigation");
        long rev=lamps.revision();
        lamps.materials()[1]++;
        check(rev!=lamps.revision(),"paint revision");
        var start=VesselPose.of(0,0,0,new Quaternionf());
        var end=VesselPose.of(1,0,0,new Quaternionf().rotationY((float)Math.PI/2));
        check(!VesselPose.of(.04,0,0,new Quaternionf().rotationY(.008f)).changed(start),"deadband");
        check(VesselPose.of(.06,0,0,new Quaternionf()).changed(start),"linear change");
        check(VesselPose.of(0,0,0,new Quaternionf().rotationX(.009f)).changed(start),"angular change");
        check(!VesselPose.of(0,0,0,new Quaternionf(0,0,0,-1)).changed(start),"quaternion double cover");
        var w=new PoseWindow();
        w.accept(start,100000000); w.accept(end,150000000); w.sample(175000000);
        check(w.position.x==.5 && Math.abs(w.rotation.transform(new Vector3f(1,0,0)).z+.7071)<.001,"slerp");
        for(int q=1;q<=3;q++) {
            check(!VesselRange.active(false,256,q,256,4096),"strict enter");
            check(VesselRange.active(false,257,q,256,4096),"enter");
            check(VesselRange.active(true,208,q,256,4096),"hold");
            check(!VesselRange.active(true,207.99,q,256,4096),"near override");
            check(!VesselRange.active(true,4097,q,256,4096),"maximum");
            check(VesselRange.step(257,q,256)==1 && VesselRange.step(4000,q,256)==4,"lod bands");
        }
        check(!VesselRange.active(true,400,0,256,4096),"off");
        check(!VesselRange.expired(9000,1000,false),"grace");
        check(VesselRange.expired(9001,1000,false),"stale remote");
        check(!VesselRange.expired(9001,1000,true),"local");
        check(!VesselRange.renewed(32,new long[]{33,34}),"retire missing id");
        check(VesselRange.renewed(32,new long[]{33,32}),"stationary renewal");
        System.out.println("Geometry, light, pose and range checks: "+count);
        var b=new FriendlyByteBuf(Unpooled.buffer());
        var snap=new VesselSnapshot(21,91,30000000,62,30000000,3,lamps.revision(),1,1,1,lamps);
        VesselSnapshot.encode(snap,b);
        var received=VesselSnapshot.decode(b);
        check(received.cells().revision()==snap.revision()&&received.x()==snap.x(),"snapshot");
        VesselSnapshot.encode(VesselSnapshot.remove(21,0),b);
        check(VesselSnapshot.decode(b).cells()==null,"remove");
        VesselPosePacket.encode(new VesselPosePacket(21,91,end),b);
        check(VesselPosePacket.decode(b).pose().equals(end),"pose");
        VesselLease.encode(new VesselLease(new long[]{1,77,91}),b);
        check(VesselLease.decode(b).ships()[2]==91,"lease");
        b.writeLong(1); b.writeVarInt(0); b.writeVarInt(65537);
        try { VesselSnapshot.decode(b); throw new AssertionError("unsafe length"); }
        catch(io.netty.handler.codec.DecoderException expected){count++;}
        b.release();
        System.out.println("Including packet checks: "+count);
    }
}

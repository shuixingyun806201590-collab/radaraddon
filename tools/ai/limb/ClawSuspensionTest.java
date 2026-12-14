package com.yourname.radaraddon.limb;

import net.minecraft.world.phys.Vec3;
import net.minecraft.network.FriendlyByteBuf;
import io.netty.buffer.Unpooled;

public class ClawSuspensionTest {
	public static void main(String[] args) {
		Vec3 zero=Vec3.ZERO, f=new Vec3(0,0,1);
		for(int i=0;i<64;i++) {
			Vec3 v=ClawSuspension.goal(i,f,zero,zero,zero,zero,10);
			assert v.length()<=0.19001;
			assert Math.signum(v.x)==Integer.signum((i>>2&1)-(i>>3&1));
			assert Math.signum(v.y)==Integer.signum((i>>4&1)-(i>>5&1));
			assert Math.signum(v.z)==Integer.signum((i&1)-(i>>1&1));
			FriendlyByteBuf buf=new FriendlyByteBuf(Unpooled.buffer());
			LimbDrivePacket.encode(new LimbDrivePacket(128|i,314),buf);
			var p=LimbDrivePacket.decode(buf);
			assert p.keys==(128|i) && p.seq==314;
			buf.release();
		}
		for(double mass:new double[]{200,100000,1000000}) {
			Vec3 g=zero,pos=zero,v=zero,wall=new Vec3(4,0,0);
			for(int i=0;i<160;i++) {
				int k=i<16?16:i<36?1:0;
				g=ClawSuspension.goal(k,f,g,pos,pos,wall,10);
				for(int n=0;n<3;n++) {
					double[] a=LimbTentacleAnchor.grip(pos.x,pos.y,pos.z,v.x,v.y,v.z,g.x,g.y+ClawSuspension.bias(),g.z,mass,9.81,1);
					v=v.add(new Vec3(a[0],a[1],a[2]).scale(1/mass).add(0,-9.81,0).scale(1.0/60));
					pos=pos.add(v.scale(1.0/60));
				}
			}
			assert pos.y>2 && pos.z>2 && g.distanceTo(pos)<0.005 && v.length()<0.005 : pos;
			System.out.println(mass+" kg "+pos+" settled");
		}
		Vec3 limit=ClawSuspension.goal(16,f,zero,zero,new Vec3(0,9.4,0),zero,10);
		assert limit.length()<1e-5;
	}
}

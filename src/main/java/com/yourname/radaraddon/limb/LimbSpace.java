package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
import java.util.*;

/** Affine snapshot for repeated world samples during one IK solve. */
final class LimbSpace {
	final Object ship;
	final AABB bounds;
	private final Vec3 origin,p,x,y,z;
	private LimbSpace(Object ship,AABB bounds,Vec3 origin,Vec3 p,Vec3 a,Vec3 b,Vec3 c) {
		this.ship=ship; this.bounds=bounds; this.origin=origin; this.p=p;
		x=a.subtract(p); y=b.subtract(p); z=c.subtract(p);
	}
	static List<LimbSpace> near(Level level,Vec3 o,double r,Object skip) {
		List<LimbSpace> list=new ArrayList<>();
		AABB region=new AABB(o,o).inflate(r);
		for (Object s:VsPhysics.rayShips(level,o.add(-r,-r,-r),o.add(r,r,r))) {
			if (skip!=null && VsPhysics.shipId(skip)==VsPhysics.shipId(s)) continue;
			AABB box=VsPhysics.worldBounds(s);
			if (box==null || !box.intersects(region)) continue;
			Vec3 p=VsPhysics.pointToLocal(s,o,false), a=VsPhysics.pointToLocal(s,o.add(1,0,0),false),
				b=VsPhysics.pointToLocal(s,o.add(0,1,0),false), c=VsPhysics.pointToLocal(s,o.add(0,0,1),false);
			if (p!=null && a!=null && b!=null && c!=null) list.add(new LimbSpace(s,box.inflate(0.1),o,p,a,b,c));
		}
		return list;
	}
	Vec3 local(double a,double b,double c) {
		a-=origin.x; b-=origin.y; c-=origin.z;
		return new Vec3(p.x+x.x*a+y.x*b+z.x*c,p.y+x.y*a+y.y*b+z.y*c,p.z+x.z*a+y.z*b+z.z*c);
	}
}

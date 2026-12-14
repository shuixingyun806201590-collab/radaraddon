package com.yourname.radaraddon.limb;
public class ClawRouteTest {
	public static void main(String[] args) {
		ClawRoute.Cost wall=(x,y,z)->x==4?1:0;
		ClawRoute.Cost door=(x,y,z)->x==4 && !(z==3 && y==0)?1:0;
		var route=ClawRoute.find(0,0,0,8,0,0,door,true);
		if (route.size()!=14 || route.stream().noneMatch(a->a[0]==4 && a[2]==3)) throw new AssertionError("door");
		if (ClawRoute.find(0,0,0,8,0,0,wall,true).size()!=8) throw new AssertionError("wall");
		if (!ClawRoute.find(0,0,0,8,0,0,wall,false).isEmpty()) throw new AssertionError("permission");
		if (!ClawRoute.find(0,0,0,8,0,0,(x,y,z)->x==4?-1:0,true).isEmpty()) throw new AssertionError("protected");
		if (ClawRoute.find(8,0,0,0,0,0,door,false).size()!=14) throw new AssertionError("exit");
		System.out.println("5 route checks passed");
	}
}

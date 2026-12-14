package com.yourname.radaraddon.limb;

import java.util.*;

/** Short, bounded search. Cells are payload bottom centres; six neighbours prevent corner cuts. */
final class ClawRoute {
	interface Cost { int at(int x,int y,int z); }
	private record Step(int x,int y,int z,int cost,int rank,Step prev) {}
	private static final int[][] DIR={{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}};
	private static int dist(int x,int y,int z){return Math.abs(x)+Math.abs(y)+Math.abs(z);}
	static List<int[]> find(int x,int y,int z,int tx,int ty,int tz,Cost cells,boolean breach) {
		if (dist(tx-x,ty-y,tz-z)>96) return List.of();
		List<int[]> open=search(x,y,z,tx,ty,tz,cells,false);
		return open.isEmpty() && breach ? search(x,y,z,tx,ty,tz,cells,true) : open;
	}
	private static List<int[]> search(int x,int y,int z,int tx,int ty,int tz,Cost cells,boolean breach) {
		Map<Long,Integer> seen=new HashMap<>();
		var open=new PriorityQueue<Step>(Comparator.comparingInt(Step::rank).thenComparingInt(p->-p.cost));
		open.add(new Step(x,y,z,0,0,null));
		int budget=640;
		while (!open.isEmpty() && budget-->0) {
			Step p=open.remove();
			if (p.x==tx && p.y==ty && p.z==tz) {
				var out=new ArrayList<int[]>();
				for (;p.prev!=null;p=p.prev) out.add(new int[]{p.x,p.y,p.z});
				Collections.reverse(out);
				return out;
			}
			for (int[] d:DIR) {
				int a=p.x+d[0], b=p.y+d[1], c=p.z+d[2];
				if (dist(a-x,b-y,c-z)+dist(a-tx,b-ty,c-tz)>dist(tx-x,ty-y,tz-z)+16) continue;
				long key=((long)(a-x+128)<<20)|((long)(b-y+128)<<10)|(c-z+128);
				int next=p.cost+1;
				if (seen.getOrDefault(key,Integer.MAX_VALUE)<=next) continue;
				int obstacle=cells.at(a,b,c);
				if (obstacle<0 || (obstacle>0 && !breach)) continue;
				next+=obstacle*2;
				if (seen.getOrDefault(key,Integer.MAX_VALUE)<=next) continue;
				seen.put(key,next);
				open.add(new Step(a,b,c,next,next+(breach?2:1)*dist(a-tx,b-ty,c-tz),p));
			}
		}
		return List.of();
	}
}

package com.yourname.radaraddon.campaign.city;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Random;

public class GapCheck {
    static long key(int x,int z) { return (long)x << 32 | (z & 0xffffffffL); }
    static HashSet<Long> old(int x0,int z0,int reach,CityGapReach.Ground ground) {
        HashSet<Long> cells = new HashSet<>();
        ArrayDeque<int[]> q = new ArrayDeque<>();
        q.add(new int[]{x0,z0,0});
        cells.add(key(x0,z0));
        while (!q.isEmpty()) {
            int[] e=q.poll();
            if (e[2]>=reach) continue;
            for(int dx=-1;dx<=1;dx++) for(int dz=-1;dz<=1;dz++) {
                int x=e[0]+dx,z=e[1]+dz;
                if(cells.contains(key(x,z))||!ground.free(x,z)) continue;
                cells.add(key(x,z));
                q.add(new int[]{x,z,e[2]+1});
            }
        }
        return cells;
    }
    public static void main(String[] args) {
        int comparisons=0;
        Random random=new Random(88);
        for(int radius: new int[]{0,1,7,22}) {
            CityGapReach visit=new CityGapReach(radius);
            for(int test=0;test<120;test++) {
                int a=random.nextInt(20000)-10000,b=random.nextInt(20000)-10000;
                boolean[][] dry=new boolean[45][45];
                for(boolean[] column:dry) for(int i=0;i<45;i++) column[i]=random.nextInt(100)<(test%6)*20;
                CityGapReach.Ground g=(x,z)->dry[x-a+22][z-b+22];
                var expected=old(a,b,radius,g);
                visit.search(a,b,g);
                for(int i=-24;i<=24;i++) for(int j=-24;j<=24;j++) {
                    if (visit.contains(a+i,b+j)!=expected.contains(key(a+i,b+j))) throw new AssertionError();
                    comparisons++;
                }
            }
        }
        System.out.println("PASS gap reachable set "+comparisons+" cell comparisons");
    }
}

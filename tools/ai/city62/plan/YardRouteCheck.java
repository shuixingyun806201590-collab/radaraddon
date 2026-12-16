package com.yourname.radaraddon.campaign.city;

import java.util.Arrays;
import java.util.Random;

/** Compare the lazy door-to-street search with the original full multi-source BFS. */
public final class YardRouteCheck {
    private static final int[][] DIR = {{0,-1},{1,0},{0,1},{-1,0}};

    public static void main(String[] args) throws ReflectiveOperationException {
        var constructor = CityPlanner.class.getDeclaredConstructor(CityTerrain.class,CityParams.class,int.class,int.class,long.class);
        constructor.setAccessible(true);
        var planner = constructor.newInstance(new CityHeights(0,0,16,63),new CityParams(),0,0,42L);
        var route = CityPlanner.class.getDeclaredMethod("yardRoute",int.class,int.class,int.class,int.class,
                boolean[].class,int[].class,int[].class,int[].class,int[].class,int[].class);
        route.setAccessible(true);
        Random rng = new Random(6124);
        int checked=0, reachable=0;
        for (int test=0;test<100;test++) {
            int size=test<90 ? 11+rng.nextInt(28) : 83, n=size*size;
            int[] ground=new int[n], street=new int[n], dist=new int[n], par=new int[n], queue=new int[n];
            boolean[] walk=new boolean[n];
            for (int k=0;k<n;k++) {
                ground[k]=70+(test%3==0 ? rng.nextInt(4) : 0);
                boolean paved=test>=90 ? k==0 : rng.nextInt(23)==0;
                street[k]=paved ? ground[k] : Integer.MIN_VALUE;
                walk[k]=!paved && (test%2==0 || rng.nextInt(5)!=0);
            }
            int[] expected=original(size,ground,street,walk);
            Arrays.fill(dist,-1);
            for (int trial=0; trial<180; trial++) {
                int door=rng.nextInt(n);
                if (!walk[door]) continue;
                boolean reached=(boolean)route.invoke(planner,door,size,0,0,walk,ground,street,par,dist,queue);
                if (reached != (expected[door]!=-2)) throw new AssertionError("reachability "+test+"/"+door);
                if (reached) {
                    reachable++;
                    for (int k=door;k!=-1;k=expected[k]) {
                        if (par[k]!=expected[k]) throw new AssertionError("path "+test+"/"+door+"/"+k);
                    }
                }
                checked++;
            }
        }
        if (reachable==0 || reachable==checked) throw new AssertionError("coverage");
        System.out.println("yard routes checked="+checked+" reached="+reachable);
    }

    private static int[] original(int size,int[] ground,int[] street,boolean[] walk) {
        int[] par=new int[walk.length], queue=new int[walk.length], depth=new int[walk.length];
        Arrays.fill(par,-2);
        int head=0,tail=0;
        for (int k=0;k<walk.length;k++) if (walk[k]) {
            for (int[] step : DIR) {
                int x=k%size+step[0], z=k/size+step[1];
                if (x<0 || z<0 || x>=size || z>=size) continue;
                int y=street[z*size+x];
                if (y!=Integer.MIN_VALUE && Math.abs(y-ground[k])<=1) {
                    par[k]=-1;
                    queue[tail++]=k;
                    break;
                }
            }
        }
        while (head<tail) {
            int k=queue[head++];
            if (depth[k]>=CityPlanner.YARD_PATH) continue;
            for (int[] step : DIR) {
                int x=k%size+step[0], z=k/size+step[1];
                if (x<0 || z<0 || x>=size || z>=size) continue;
                int m=z*size+x;
                if (par[m]!=-2 || !walk[m] || Math.abs(ground[m]-ground[k])>1) continue;
                depth[m]=depth[k]+1;
                par[m]=k;
                queue[tail++]=m;
            }
        }
        return par;
    }
}

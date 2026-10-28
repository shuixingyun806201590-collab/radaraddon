package com.yourname.radaraddon.destruction;

import java.util.Arrays;

/**
 * BLAST-4: the cell offsets of a radius-r field, nearest first, each with its parent (the offset one block back towards the
 * centre, round(o(1-1/|o|)), always visited earlier) and the path from the parent. Shared by every blast of that radius.
 */
final class DestructionCraterPlan {
    final int radius,size;
    final byte[] x,y,z;
    final int[] parent;
    final float[] dist,step;

    private DestructionCraterPlan(int radius,int size){
        this.radius=radius;this.size=size;x=new byte[size];y=new byte[size];z=new byte[size];parent=new int[size];dist=new float[size];step=new float[size];
    }

    static DestructionCraterPlan build(int r){
        int n=2*r+1,count=0;
        long[] keyed=new long[n*n*n];
        for(int a=-r;a<=r;a++)for(int b=-r;b<=r;b++)for(int c=-r;c<=r;c++){
            int d2=a*a+b*b+c*c;
            // Sorted by |o|^2, ties in a fixed order: the visiting order never depends on hashing.
            if(d2<=r*r)keyed[count++]=(long)d2<<24|(long)(a+r)<<16|(long)(b+r)<<8|(c+r);
        }
        Arrays.sort(keyed,0,count);
        var plan=new DestructionCraterPlan(r,count);
        int[] at=new int[n*n*n];Arrays.fill(at,-1);
        for(int q=0;q<count;q++){
            long k=keyed[q];int a=(int)(k>>16&255)-r,b=(int)(k>>8&255)-r,c=(int)(k&255)-r;
            plan.x[q]=(byte)a;plan.y[q]=(byte)b;plan.z[q]=(byte)c;plan.dist[q]=(float)Math.sqrt(a*a+b*b+c*c);
            at[((a+r)*n+b+r)*n+c+r]=q;
        }
        for(int q=1;q<count;q++){
            double d=plan.dist[q],f=1-1/d;
            int a=(int)Math.round(plan.x[q]*f),b=(int)Math.round(plan.y[q]*f),c=(int)Math.round(plan.z[q]*f);
            int p=at[((a+r)*n+b+r)*n+c+r];
            plan.parent[q]=p;plan.step[q]=plan.dist[q]-plan.dist[p];
        }
        return plan;
    }
}

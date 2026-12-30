package com.yourname.radaraddon.campaign.client;

import com.yourname.radaraddon.campaign.CampaignRegion;
import com.yourname.radaraddon.campaign.city.CityParams;
import java.util.Arrays;
import java.util.BitSet;
import static com.yourname.radaraddon.campaign.client.XaeroTerrain.*;

/** World-space grid shared by consecutive control snapshots. All morphology acts on private copies. */
final class XaeroLand {
    static final byte ENEMY=1, FRIEND=2;
    final int x,z,w,h,step;
    private final byte[] terrain;

    XaeroLand(CampaignRegion region,ControlLayer grid,XaeroTerrain source) {
        if (valid(grid)) {
            x=grid.x; z=grid.z; w=grid.w; h=grid.h; step=grid.step;
        } else {
            // Before the live survey, sample the nearest city districts using the same coast.
            x=(int)Math.floor(Arrays.stream(region.x).min().orElse(0));
            z=(int)Math.floor(Arrays.stream(region.z).min().orElse(0));
            double width=Arrays.stream(region.x).max().orElse(x)-x;
            double height=Arrays.stream(region.z).max().orElse(z)-z;
            step=Math.max(1,(int)Math.ceil(Math.max(width,height)/320));
            w=Math.max(1,Math.min(321,1+(int)(width/step)));
            h=Math.max(1,Math.min(321,1+(int)(height/step)));
        }
        terrain=new byte[w*h];
        double[] scratch=new double[6], crosses=new double[12];
        for (int j=0;j<h;j++) {
            double pz=z+(j+.5)*step;
            int n=0;
            for (int i=0,k=11;i<12;k=i++) {
                double a=region.z[k],b=region.z[i];
                if ((a>pz)!=(b>pz))
                    crosses[n++]=region.x[k]+(region.x[i]-region.x[k])*(pz-a)/(b-a);
            }
            Arrays.sort(crosses,0,n);
            for (int i=1;i<n;i+=2) {
                int left=Math.max(0,(int)Math.ceil((crosses[i-1]-x)/step-.5));
                int right=Math.min(w,(int)Math.ceil((crosses[i]-x)/step-.5));
                for (int c=left;c<right;c++) terrain[j*w+c]=source.sample(x+(c+.5)*step,pz,scratch);
            }
        }
        // Permanent exclusions (spawn / beds) remain transparent. Animated site holes are gameplay only.
        for (var hole:region.exclusions) {
            int left=Math.max(0,(int)Math.floor((hole.x-hole.y-x)/step));
            int right=Math.min(w,(int)Math.ceil((hole.x+hole.y-x)/step));
            int top=Math.max(0,(int)Math.floor((hole.z-hole.y-z)/step));
            int end=Math.min(h,(int)Math.ceil((hole.z+hole.y-z)/step));
            for (int j=top;j<end;j++) for (int i=left;i<right;i++) {
                double dx=x+(i+.5)*step-hole.x,dz=z+(j+.5)*step-hole.z;
                if (dx*dx+dz*dz<hole.y*hole.y) terrain[j*w+i]=OUT;
            }
        }
        // An isolated sub-grid depression in the coast field may be an inland pond.
        // The sea and any extensive water body can never be claimed by closing the blue mask.
        int[] queue=new int[w*h];
        BitSet seen=new BitSet();
        for (int i=0;i<terrain.length;i++) if (terrain[i]==SEA && !seen.get(i)) {
            int size=flood(terrain,seen,queue,i);
            if (size<=9 && enclosed(terrain,queue,size))
                for (int k=0;k<size;k++) terrain[queue[k]]=WATER;
        }
    }

    static boolean valid(ControlLayer g) {
        return g.step>0 && g.w>0 && g.h>0 && (long)g.w*g.h<=524288;
    }

    boolean sameShape(ControlLayer g) {
        return g.x==x && g.z==z && g.w==w && g.h==h && g.step==step;
    }

    byte[] landOnly() {
        byte[] mask=new byte[terrain.length];
        for(int i=0;i<mask.length;i++)if(terrain[i]==LAND)mask[i]=FRIEND;
        return mask;
    }

    byte[] colors(ControlLayer g,int[] towns) {
        boolean live=valid(g);
        byte[] sides=new byte[w*h];
        for (int i=0;i<sides.length;i++) {
            if (terrain[i]==OUT || terrain[i]==SEA) continue;
            if (live && g.blue.get(i)) sides[i]=FRIEND;
            else if (terrain[i]==LAND) sides[i]=live ? ENEMY : district(i,towns);
        }
        // Fill only between *matching* banks. A river may flow into an ocean, but SEA is never bridged.
        byte[] before=sides.clone();
        for (int i=0;i<sides.length;i++) if (terrain[i]==WATER && sides[i]==0) {
            byte across=banks(before,i,1,i%w,w),along=banks(before,i,w,i/w,h);
            if (across==0 || along==0 || across==along) sides[i]=(byte)(across|along);
        }
        if (!live) return sides;
        // One simultaneous pass removes a thin spur, never growing the perimeter into water.
        System.arraycopy(sides,0,before,0,sides.length);
        for (int j=1;j<h-1;j++) for (int i=j*w+1;i<(j+1)*w-1;i++) {
            if (before[i]==0) continue;
            byte opposite=(byte)(3-before[i]);
            int votes=0;
            for (int a=i-w;a<=i+w;a+=w) for (int b=a-1;b<=a+1;b++) if (before[b]==opposite) votes++;
            if (votes>=6) sides[i]=opposite;
        }
        // Never erase a sizable enemy pocket. A larger fill needs a known surrounded town centre.
        int[] queue=new int[w*h];
        BitSet seen=new BitSet();
        for (int k=0;k+2<towns.length;k+=3) {
            if (towns[k+2]!=0) continue;
            int cx=Math.floorDiv(towns[k]-x,step),cz=Math.floorDiv(towns[k+1]-z,step);
            int i=cz*w+cx;
            if (cx<0 || cx>=w || cz<0 || cz>=h || sides[i]!=ENEMY || seen.get(i)) continue;
            int n=flood(sides,seen,queue,i);
            double radius=CityParams.CAPITAL_RADIUS+step*1.5;
            if (n>Math.PI*radius*radius/step/step || !enclosed(sides,queue,n)) continue;
            boolean local=true;
            for (int a=0;a<n;a++) {
                double dx=x+(queue[a]%w+.5)*step-towns[k],dz=z+(queue[a]/w+.5)*step-towns[k+1];
                if (dx*dx+dz*dz>radius*radius) { local=false; break; }
            }
            if (local) for (int a=0;a<n;a++) sides[queue[a]]=FRIEND;
        }
        return sides;
    }

    private byte district(int cell,int[] towns) {
        double px=x+(cell%w+.5)*step,pz=z+(cell/w+.5)*step,best=Double.POSITIVE_INFINITY;
        byte side=0;
        for (int i=0;i+2<towns.length;i+=3) {
            double dx=px-towns[i],dz=pz-towns[i+1],d=dx*dx+dz*dz;
            if (d<best) { best=d; side=towns[i+2]==0 ? ENEMY : FRIEND; }
        }
        return side;
    }

    private byte banks(byte[] sides,int i,int stride,int pos,int size) {
        int a=1,b=1;
        // Bound the search in world units even when the grid is coarse.
        int width=Math.max(2,Math.min(8,224/step));
        while (a<=width && a<=pos && terrain[i-a*stride]==WATER) a++;
        while (b<=width && b<size-pos && terrain[i+b*stride]==WATER) b++;
        if (a+b>width+1 || a>pos || b>=size-pos) return 0;
        byte side=sides[i-a*stride];
        return side==sides[i+b*stride] ? side : 0;
    }

    private int flood(byte[] map,BitSet seen,int[] cells,int start) {
        byte kind=map[start];
        int n=1;
        cells[0]=start;
        seen.set(start);
        for (int i=0;i<n;i++) {
            int k=cells[i];
            for (int d=0;d<4;d++) {
                int next=switch(d) { case 0 -> k%w==0 ? -1 : k-1; case 1 -> k%w==w-1 ? -1 : k+1;
                    case 2 -> k-w; default -> k+w; };
                if (next>=0 && next<map.length && map[next]==kind && !seen.get(next)) {
                    cells[n++]=next;
                    seen.set(next);
                }
            }
        }
        return n;
    }

    private boolean enclosed(byte[] map,int[] cells,int n) {
        for (int i=0;i<n;i++) {
            int k=cells[i];
            if (k<w || k>=w*(h-1) || k%w==0 || k%w==w-1
                    || map[k-1]==0 || map[k+1]==0 || map[k-w]==0 || map[k+w]==0) return false;
        }
        return true;
    }
}

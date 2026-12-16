package com.yourname.radaraddon.client.worldmap;

import com.yourname.radaraddon.gps.GpsTileData;

/** Colour relief derived from one frozen GPS tile. No client state and no writes to the source atlas. */
public final class RadioRelief {
    private RadioRelief(){}
    public static int side(int lod){return lod==0?512:256;}
    private static final int WATER=1,GROUND=2,WOOD=3,ROAD=4,ROOF=5,EARTH=6;
    private static int tint(int r,int g,int b,float f,int v){
        return 0xff000000 | clamp((int)(r*f)+v)<<16 | clamp((int)(g*f)+v)<<8 | clamp((int)(b*f)+v);
    }
    private static int clamp(int n){return Math.max(0,Math.min(255,n));}

    /** A local lower envelope, in place of a hard-coded city or sea elevation. */
    private static int[] floor(short[] h,byte[] quality,int radius){
        int[] a=new int[h.length],b=new int[h.length];
        for(int i=0;i<h.length;i++)a[i]=quality[i]==0 || h[i]==Short.MIN_VALUE?Integer.MAX_VALUE:h[i];
        for(int step=1;step<=radius;step*=2){
            for(int i=0;i<h.length;i++){
                int x=i&255,m=a[i];
                if(x>=step)m=Math.min(m,a[i-step]);
                if(x+step<256)m=Math.min(m,a[i+step]);
                b[i]=m;
            }
            int span=step*256;
            for(int i=0;i<h.length;i++){
                int m=b[i];
                if(i>=span)m=Math.min(m,b[i-span]);
                if(i+span<h.length)m=Math.min(m,b[i+span]);
                a[i]=m;
            }
        }
        return a;
    }
    public static int[] paint(GpsTileData tile){
        int lod=tile.lod(),side=side(lod),scale=side/256,span=1<<lod;
        int[] rgb=tile.colors(),out=new int[side*side];
        short[] h=tile.heights();byte[] q=tile.quality();
        int[] base=floor(h,q,Math.max(1,8>>lod));
        byte[] type=new byte[h.length];
        float[] dem=new float[h.length],work=new float[h.length];
        for(int i=0;i<h.length;i++){
            if(q[i]==0 || GpsTileData.blank(rgb[i]))continue;
            int c=rgb[i],r=c>>16&255,g=c>>8&255,b=c&255;
            int up=h[i]==Short.MIN_VALUE || base[i]==Integer.MAX_VALUE?0:h[i]-base[i];
            boolean green=g>r*1.06 && g>b*1.1;
            boolean neutral=Math.max(r,Math.max(g,b))-Math.min(r,Math.min(g,b))<17;
            int kind=b>r+35 && b>g+20 && up<=5?WATER:
                green?(g-r>54 && r<112 && up>=2?WOOD:GROUND):
                neutral && up<=5 && g>=70 && g<191?ROAD:
                (lod<=2 && up>=6 && (neutral || r>g*1.2 || r>b*1.15))?ROOF:EARTH;
            type[i]=(byte)kind;
            dem[i]=h[i]==Short.MIN_VALUE?0:kind==WOOD?h[i]-Math.min(5,up):kind==ROOF?base[i]:h[i];
        }
        // Soften small voxel steps on open terrain. Do not extrapolate relief into unknown areas.
        for(int pass=0;pass<(lod==0?9:3);pass++){
            for(int i=0;i<h.length;i++){
                float here=dem[i];int x=i&255;
                if(type[i]==0 || h[i]==Short.MIN_VALUE){work[i]=here;continue;}
                float west=x>0&&type[i-1]!=0&&h[i-1]!=Short.MIN_VALUE?dem[i-1]:here;
                float east=x<255&&type[i+1]!=0&&h[i+1]!=Short.MIN_VALUE?dem[i+1]:here;
                float north=i>=256&&type[i-256]!=0&&h[i-256]!=Short.MIN_VALUE?dem[i-256]:here;
                float south=i<65280&&type[i+256]!=0&&h[i+256]!=Short.MIN_VALUE?dem[i+256]:here;
                work[i]=(4*here+west+east+north+south)*.125f;
            }
            float[] tmp=dem;dem=work;work=tmp;
        }
        for(int i=0;i<h.length;i++){
            int kind=type[i];if(kind==0)continue;
            int x=i&255,y=i>>8,z=h[i],c=rgb[i],red=c>>16&255,green=c>>8&255,blue=c&255;
            int n=y==0||type[i-256]==0||h[i-256]==Short.MIN_VALUE?i:i-256;
            int l=x==0||type[i-1]==0||h[i-1]==Short.MIN_VALUE?i:i-1;
            int r=x==255?i:i+1,d=y==255?i:i+256;
            int cr,cg,cb;float light=1;
            boolean known=z!=Short.MIN_VALUE;
            if(known && kind!=WATER){
                float gradient=((z-h[n])*.035f+(z-h[l])*.023f)/span;
                light+=Math.max(-.12f,Math.min(.14f,gradient));
                for(int t=1;t<=8 && t<=y;t++){
                    int dx=(t*3+2)>>2;if(dx>x)break;
                    int j=i-256*t-dx;
                    if(type[j]!=0 && h[j]>z+t*3.4f*span){light-=(9-t)*.042f;break;}
                }
            }
            switch(kind){
                case WATER->{int edge=Math.max(0,Math.min(14,(blue-164)/4));cr=12;cg=42+edge;cb=57+edge;}
                case GROUND->{int e=(green-150)/10;cr=41+e;cg=64+e;cb=52+e;}
                case WOOD->{cr=23;cg=47;cb=40;}
                case ROAD->{int e=Math.max(-12,Math.min(14,green-112));cr=65+e;cg=77+e;cb=78+e;}
                case ROOF->{int v=Math.min(19,Math.max(0,z-base[i]-8));cr=101+v+(red>green*1.2?10:0);cg=114+v;cb=109+v;}
                default->{cr=51;cg=61;cb=56;}
            }
            int elevationStep=Math.max(2,span);
            boolean contour=known && (kind==GROUND || kind==WOOD) &&
                (Math.floor(dem[i]/elevationStep)!=Math.floor(dem[n]/elevationStep) ||
                 Math.floor(dem[i]/elevationStep)!=Math.floor(dem[l]/elevationStep));
            int noise=(((i*1664525+1013904223)>>>20)&7)-3;
            for(int v=0;v<scale;v++)for(int u=0;u<scale;u++){
                boolean high=(u==0 && type[l]!=kind || v==0 && type[n]!=kind);
                boolean low=(u==scale-1 && type[r]!=kind || v==scale-1 && type[d]!=kind);
                int shade=kind==WOOD?noise:noise/3;
                if(kind==ROOF)shade+=high?34:low?-14:0;
                else if(kind==WATER)shade+=high||low?24:0;
                else if(kind==ROAD)shade+=high||low?9:0;
                else if(contour && u+v==0)shade+=24;
                else if(high)shade+=6;
                out[(y*scale+v)*side+x*scale+u]=tint(cr,cg,cb,light,shade);
            }
        }
        return out;
    }
}

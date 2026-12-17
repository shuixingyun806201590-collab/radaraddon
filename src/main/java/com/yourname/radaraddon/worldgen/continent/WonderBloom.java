package com.yourname.radaraddon.worldgen.continent;

import static java.lang.Math.*;
import static com.yourname.radaraddon.worldgen.continent.WonderSite.*;
import static com.yourname.radaraddon.worldgen.continent.WonderColumn.Rock;

/** A garden is sampled in world space. All shoots grow out from a support and stop
 * at the first obstruction. Keep both ends independent, especially over rivers. */
final class WonderBloom {
    interface Sink {boolean put(int x,int y,int z,Rock rock);}
    private WonderBloom(){}
    static boolean suitable(WonderColumn c){
        return !c.apron && !c.trail && c.lintel-c.opening>=5 && c.lintel<=c.top;
    }

    // Retain the centres of the old lanterns so new bushes wrap their sides too.
    private static boolean centre(int x,int z,long seed){
        long k=hash(seed,floorDiv(x,6),floorDiv(z,6));
        return floorMod(x,6)==1+(k&3) && floorMod(z,6)==1+((k>>>9)&3);
    }
    private static boolean fringe(int x,int z,long seed){
        return centre(x-1,z,seed)||centre(x+1,z,seed)||centre(x,z-1,seed)||centre(x,z+1,seed);
    }
    private static Rock leaf(long k,double bud){
        return bud>.25 && (k&3)!=0 ? Rock.FLOWER : (k&4)==0 ? Rock.LEAF : Rock.SHADE;
    }

    static void draw(WonderSite site,int x,int z,int floor,int ceiling,boolean soil,boolean roof,
                     boolean bank,boolean planted,Sink out){
        int gap=ceiling-floor-1;
        if(gap<5)return;
        long seed=site.key(),k=hash(seed^49277,x,z);
        double bud=noise(seed^991,x*.123,z*.123)+.26*noise(seed^921,x*.31,z*.31);
        if(soil){
            double lush=noise(seed^662,x*.071,z*.071)+.46*noise(seed^197,x*.23,z*.23)+(bank?.29:0);
            if(planted || centre(x,z,seed)){
                // Existing protruding lights stay intact. Cap them with flowering foliage.
                if(planted||out.put(x,floor+1,z,(k&64)==0?Rock.GLOW:Rock.PEARL))
                    out.put(x,floor+2,z,Rock.FLOWER);
            }else if(fringe(x,z,seed) || lush>.61 && (k&7)!=0){
                int h=min(gap-4,1+(int)max(0,(lush-.42)*2.55+rand(k)*.6));
                for(int d=1;d<=h;d++){
                    Rock b=d<h && lush>.99?Rock.OAK:leaf(k+d,bud+.09*d);
                    if(!out.put(x,floor+d,z,b))break;
                }
            }else if((k&7)==0 || lush<-.48 && (k&3)==0){
                out.put(x,floor+1,z,Rock.FILM);
            }else if(lush>-.53 && (k&15)!=0){
                Rock herb=bud>.32 ? ((k&1)==0?Rock.BLOOM:Rock.STAR)
                        : lush>.23 ? ((k&3)==1?Rock.AZALEA:Rock.FERN) : Rock.CARPET;
                out.put(x,floor+1,z,herb);
            }
        }
        if(!roof || gap<8)return;
        // Warped roots merge into mats, then break into pendants along the margins.
        double warp=noise(seed^719,x*.042,z*.042);
        double root=abs(noise(seed^701,x*.058+.38*warp,z*.061+.51*bud)+.18*bud);
        double canopy=noise(seed^7834,x*.061,z*.061)+.46*noise(seed^5461,x*.19,z*.19)
                +max(0,.34-root)*1.7;
        boolean tuft=fringe(x,z,seed^438);
        boolean curtain=centre(x,z,seed^438)||canopy>.11 && (k&7)<(canopy>.64?2:1);
        int room=gap-(soil?min(8,gap-2):10);
        if(room<1)return;
        int y=ceiling;
        if(curtain){
            int depth=min(room-1,(int)max(0,canopy*3.1));
            for(int i=0;i<depth;i++)
                if(!out.put(x,--y,z,root<.10?Rock.OAK:Rock.MOSS))return;
            int fall=min(room-depth,2+(int)(rand(k)*6+max(0,canopy)*11+max(0,warp)*6));
            for(int d=1;d<=fall;d++){
                Rock vine=d==fall?Rock.BERRIES:((k+d)%6==0?Rock.FRUIT:Rock.VINE);
                if(!out.put(x,--y,z,vine))break;
            }
        }else if(canopy>-.09 || tuft){
            int depth=min(room,1+(int)max(0,canopy*4.6+rand(k)*1.9+max(0,.12-root)*32));
            boolean twig=root<.105;
            for(int d=1;d<=depth;d++){
                Rock b=twig && d<depth?Rock.OAK:d<=depth-2?Rock.MOSS:leaf(k+d,bud);
                if(!out.put(x,--y,z,b))return;
            }
        }else if((k&7)==0){
            out.put(x,ceiling-1,z,(k&120)==0?Rock.SPORE:Rock.ROOTS);
        }
    }

    // Only exposed steps along the analytic wall. The writer checks the live face
    // before adding lichen or a leafy shelf. No cross-chunk terrain reads.
    static void wall(WonderSite site,int x,int z,int bottom,int top,WonderColumn west,WonderColumn east,
                     WonderColumn north,WonderColumn south,Sink out){
        int lo=bottom+4, hi=top-2;
        if(lo>hi)return;
        int sill=max(max(west.opening,east.opening),max(north.opening,south.opening));
        int brow=min(min(west.lintel,east.lintel),min(north.lintel,south.lintel));
        long seed=site.key()^71451;
        for(int y=lo;y<=hi;y++){
            if(y>=sill && y<brow)y=brow;
            if(y>hi)break;
            Rock face=west.solid(y)?Rock.WEST:east.solid(y)?Rock.EAST:
                    north.solid(y)?Rock.NORTH:south.solid(y)?Rock.SOUTH:null;
            if(face==null)continue;
            double wet=noise(seed,(x+z*.58)*.105+y*.024,y*.119-z*.06)
                    +.36*noise(seed^677,(z-x)*.21,y*.34);
            long k=hash(seed+y,x,z);
            if(wet>.35 && (k&3)!=0)out.put(x,y,z,leaf(k,wet-.38));
            else if(wet>-.22 || (k&7)==0)out.put(x,y,z,face);
        }
    }
}

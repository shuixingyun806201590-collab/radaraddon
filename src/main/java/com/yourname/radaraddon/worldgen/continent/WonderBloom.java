package com.yourname.radaraddon.worldgen.continent;

import static java.lang.Math.*;
import static com.yourname.radaraddon.worldgen.continent.WonderSite.*;
import static com.yourname.radaraddon.worldgen.continent.WonderColumn.Rock;

/** Native light-emitting plants for open cavities. One column owns its entire vine.
 * Floor lights sit below a flower canopy or moss carpet, never above a walking path. */
final class WonderBloom {
    interface Sink {void put(int x,int y,int z,Rock rock);}
    private WonderBloom(){}
    static boolean suitable(WonderColumn c){
        return !c.apron && !c.trail && c.lintel-c.opening>=5 && c.lintel<=c.top;
    }
    // One jittered flower centre per small cell, plus irregular colonies between centres.
    private static boolean centre(int x,int z,long seed){
        long k=hash(seed,floorDiv(x,6),floorDiv(z,6));
        return floorMod(x,6)==1+(k&3) && floorMod(z,6)==1+((k>>>9)&3);
    }

    static void draw(WonderSite site,int x,int z,int floor,int ceiling,boolean soil,boolean roof,Sink out){
        int height=ceiling-floor-1;
        if(height<4)return;
        long seed=site.key(),k=hash(seed^49277,x,z);
        double lush=noise(seed^662,x*.071,z*.071)+.46*noise(seed^197,x*.23,z*.23);
        if(soil){
            boolean flower=centre(x,z,seed) || (k&31)==0 && lush>-.32;
            if(flower){
                out.put(x,floor,z,(k&64)==0?Rock.GLOW:Rock.PEARL);
                out.put(x,floor+1,z,(k&128)==0?Rock.FLOWER:Rock.CARPET);
            }else if(lush>-.42){
                out.put(x,floor,z,Rock.MOSS);
                if(lush>.61 && (k&3)!=1)out.put(x,floor+1,z,(k&32)==0?Rock.LEAF:Rock.FLOWER);
                else if((k&3)==0)out.put(x,floor+1,z,(k&16)==0?Rock.AZALEA:Rock.FERN);
                else if((k&7)==1)out.put(x,floor+1,z,Rock.CARPET);
            }
        }
        if(!roof || height<7)return;
        double fringe=noise(seed^7834,x*.1,z*.1)+.5*noise(seed^5461,x*.26,z*.26);
        boolean anchor=centre(x,z,seed^438);
        if(anchor || (k&15)==2 && fringe>.49){
            out.put(x,ceiling,z,Rock.GLOW);
            int length=min(height-4,2+(int)((k>>>16)&3)+(int)(max(0,fringe)*10));
            for(int d=1;d<=length;d++)
                out.put(x,ceiling-d,z,d==length?Rock.BERRIES:((k+d)%6==0?Rock.FRUIT:Rock.VINE));
        }else if(fringe>.29 && (k&7)==3)out.put(x,ceiling-1,z,Rock.SPORE);
        else if(fringe>.54 && (k&3)!=0)out.put(x,ceiling-1,z,(k&16)==0?Rock.FLOWER:Rock.SHADE);
    }
}

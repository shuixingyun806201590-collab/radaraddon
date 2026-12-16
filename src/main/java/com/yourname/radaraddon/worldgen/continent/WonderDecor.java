package com.yourname.radaraddon.worldgen.continent;

import static com.yourname.radaraddon.worldgen.continent.WonderSite.*;
import static java.lang.Math.*;

/** Analytic chunk-local stamping, also used by the atlas. Anchors overlapping
 * the edge are replayed in the same order on both sides of a chunk boundary. */
final class WonderDecor {
    interface Sink { void set(int x,int y,int z,String state); }
    static final String[] BLOCKS={
        "spruce_log","spruce_leaves[persistent=true]","oak_log","oak_leaves[persistent=true]",
        "birch_leaves[persistent=true]","mossy_cobblestone","cobblestone","andesite","stone_bricks",
        "cracked_stone_bricks","mossy_stone_bricks","smooth_stone","dark_oak_log","ochre_froglight",
        "deepslate_tiles","spruce_planks","red_sandstone","cut_sandstone","blue_wool","green_wool",
        "waxed_oxidized_cut_copper","red_terracotta","bricks","polished_blackstone_bricks","white_terracotta"
    };
    private final WonderSite site;
    private final ContinentGuide guide;
    private final Sink output;
    private final int x0,z0,x1,z1;
    private final WonderColumn sample=new WonderColumn();
    private final double[] water=new double[6];
    WonderDecor(WonderSite site,ContinentGuide guide,int x0,int z0,int width,int depth,Sink output){
        this.site=site;this.guide=guide;this.x0=x0;this.z0=z0;
        this.x1=x0+width;this.z1=z0+depth;this.output=output;
    }
    private void put(int x,int y,int z,String key){
        if(x>=x0&&z>=z0&&x<x1&&z<z1)output.set(x,y,z,key);
    }
    void draw(){
        forest();
        WonderHaven h=site.haven();
        if(h==null)return;
        int cx=h.u(x0,z0),cz=h.v(x0,z0);
        int tx=h.u(x1-1,z1-1),tz=h.v(x1-1,z1-1);
        if(max(cx,tx)<-48||min(cx,tx)>113||max(cz,tz)<-32||min(cz,tz)>41)return;
        var template=WonderBlueprint.get(h.kind);
        for(int b=max(-template.radiusZ(),min(cz,tz));b<=min(template.radiusZ(),max(cz,tz));b++){
            for(int a=max(-template.radiusX(),min(cx,tx));a<=min(template.radiusX(),max(cx,tx));a++){
                int x=h.wx(a,b),z=h.wz(a,b);
                for(int j=-3;j<=template.height();j++){
                    String state=template.block(a,j,b);
                    if(state!=null)put(x,h.y+j,z,regional(state));
                }
            }
        }
        if(h.kind!=4 && max(cz,tz)>=33 && min(cz,tz)<=39)bridge(h,min(cx,tx),max(cx,tx));
    }
    private String regional(String block){
        // Keep the three reference settlements true to the approved model. Other
        // valleys use local masonry, roof tiles and different banner colours.
        return switch(site.index()+1){
            case 18,21 -> switch(block){
                case "stone_bricks" -> "cut_sandstone";
                case "andesite","tuff" -> "red_sandstone";
                case "deepslate_tiles" -> "red_terracotta";
                case "red_wool" -> "blue_wool";
                default -> block;
            };
            case 33,34,36,39 -> switch(block){
                case "red_wool" -> "green_wool";
                case "deepslate_tiles","red_terracotta" -> "waxed_oxidized_cut_copper";
                case "cracked_stone_bricks" -> "mossy_stone_bricks";
                default -> block;
            };
            case 3,6,7 -> switch(block){
                case "red_wool" -> "blue_wool";
                case "bricks","red_terracotta" -> "deepslate_tiles";
                case "stone" -> "white_terracotta";
                default -> block;
            };
            case 16,29,37 -> switch(block){
                case "deepslate_tiles" -> "bricks";
                case "stone_bricks" -> "polished_blackstone_bricks";
                default -> block;
            };
            default -> block;
        };
    }

    private void bridge(WonderHaven h,int lo,int hi){
        // A single clear stone arch. All springs are on the dry approaches, never in the channel.
        int center=h.kind==3?68:75;
        for(int a=max(lo,center-26);a<=min(hi,center+26);a++){
            int d=abs(a-center);
            int deck=h.level+11+(int)round(2.4*(1-d/26.));
            int soffit=deck-3-(int)round(9*(1-sqrt(max(0,1-(d/19.)*(d/19.)))));
            if(d>=20)soffit=h.level-6;
            for(int b=33;b<=39;b++){
                int x=h.wx(a,b),z=h.wz(a,b);
                boolean side=abs(b-36)==3;
                if(side && d<=19)put(x,soffit-1,z,BLOCKS[7]);
                for(int j=soffit;j<=deck;j++){
                    int r=(int)(hash(site.key()+j,x,z)&15);
                    put(x,j,z,side&&(j==soffit||j==deck)?BLOCKS[11]:BLOCKS[r<12?8:r==12?9:r==13?10:7]);
                }
                if(!side)continue;
                put(x,deck+1,z,BLOCKS[8]);
                if(d==20 || d==0){
                    put(x,deck+2,z,BLOCKS[12]);put(x,deck+3,z,BLOCKS[12]);
                    put(x,deck+4,z,BLOCKS[13]);put(x,deck+5,z,BLOCKS[14]);
                }
            }
        }
    }
    private boolean sample(int x,int z){
        if(guide!=null&&guide.water(x,z,water))return false;
        sample.sample(site,x,z,1.0);
        return sample.top>=67 && sample.waterTop==0 && !sample.trail;
    }
    private void forest(){
        int family=site.index()/8;
        for(int iz=floorDiv(z0-4,6);iz<=floorDiv(z1+3,6);iz++)for(int ix=floorDiv(x0-4,6);ix<=floorDiv(x1+3,6);ix++){
            long key=hash(site.key()^0x617261L,ix,iz);
            int x=ix*6+floorMod(key,6),z=iz*6+floorMod(key>>>17,6);
            if(x<x0-4||x>=x1+4||z<z0-4||z>=z1+4 || !site.near(x,z,0))continue;
            double wood=noise(site.key()^190,x*.028,z*.028);
            double p=family==2?.09:family==1?.37:.50;
            if(rand(key)>p+.58*wood || !sample(x,z))continue;
            int y=sample.top;
            if(y>146+wood*17 || sample.tint>0&&sample.tint!=5 || sample.lintel>sample.opening)continue;
            WonderHaven h=site.haven();
            if(h!=null && h.reserved(h.u(x,z),h.v(x,z)))continue;
            if(family==5&&y>site.base()+27)continue;
            if(!sample(x-2,z)||abs(sample.top-y)>4||!sample(x+2,z)||abs(sample.top-y)>4||
                    !sample(x,z-2)||abs(sample.top-y)>4||!sample(x,z+2)||abs(sample.top-y)>4)continue;
            if((key&15)<3 || family==2 && (key&1)==0){
                put(x,y+1,z,BLOCKS[(int)(key>>>25&1)+5]);
                if((key&8)>0)put(x,y+2,z,BLOCKS[7]);
                continue;
            }
            boolean pine=family==0||family==1||y>110||(key&7)<5;
            int height=pine?10+(int)(key>>>37&7):7+(int)(key>>>38&3);
            String leaf=BLOCKS[pine?1:(key&16)==0?3:4];
            for(int j=1;j<height;j++)put(x,y+j,z,BLOCKS[pine?0:2]);
            for(int k=0;k<=(pine?height-4:5);k++){
                int radius=pine?(k==0?0:k<=2?1:min(4,1+k/5+(k%3==1?1:0))):(k==0||k==5?2:3);
                for(int a=-radius;a<=radius;a++)for(int b=-radius;b<=radius;b++){
                    if(a==0&&b==0&&k>0)continue;
                    int cut=(int)(hash(key+k,a,b)&3);
                    if(a*a+b*b>radius*radius+(radius>=2?cut-1:0))continue;
                    put(x+a,y+height-k,z+b,leaf);
                }
            }
        }
    }
}

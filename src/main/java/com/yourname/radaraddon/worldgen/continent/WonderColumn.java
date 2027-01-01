package com.yourname.radaraddon.worldgen.continent;

import static java.lang.Math.*;

/** Reused by the 4x4 density cell, the surface pass and the offline survey. Elevations
 * are inclusive block Y. Only a reserved terrace or channel can lower base terrain. */
final class WonderColumn {
    static final int FLOOR=56, CEILING=308;
    enum Rock {
        AIR("air"), STONE("stone"), GREY("andesite"), BLACK("blackstone"), BASALT("basalt"),
        SLATE("deepslate"), WHITE("calcite"), CHALK("diorite"), ICE("packed_ice"), BLUE("blue_ice"),
        SNOW("snow_block"), RUST("red_sandstone"), OCHRE("orange_terracotta"), RED("terracotta"),
        SUN("yellow_terracotta"), SALT("white_terracotta"), LAVA_ROCK("magma_block"),
        MOSS("moss_block"), GRASS("grass_block"), TUFF("tuff"), SOIL("rooted_dirt"),
        OAK("dark_oak_wood"), FIR("spruce_wood"), BIRCH("birch_wood"), BARK("stripped_spruce_wood"),
        LEAF("azalea_leaves[persistent=true]"), FLOWER("flowering_azalea_leaves[persistent=true]"),
        VIOLET("amethyst_block"), CYAN("dark_prismarine"), LIGHT("sea_lantern"), GREEN("prismarine"),
        OBSIDIAN("obsidian"), ROSE("pink_terracotta"), GRANITE("granite"), BROWN("brown_terracotta"),
        PALE("smooth_basalt"), MUD("mud"), SANDSTONE("sandstone"), SAND("sand"), WATER("water"),
        GRAVEL("gravel"), COARSE("coarse_dirt"),
        NEEDLES("spruce_leaves[persistent=true]"), SHADE("dark_oak_leaves[persistent=true]"),
        PINK("cherry_leaves[persistent=true]"), LICHEN("mossy_cobblestone"),
        GLOW("shroomlight"), PEARL("pearlescent_froglight"), CARPET("moss_carpet"),
        AZALEA("flowering_azalea"), FERN("fern"), SPORE("spore_blossom"),
        VINE("cave_vines_plant[berries=false]"), FRUIT("cave_vines_plant[berries=true]"),
        BERRIES("cave_vines[age=25,berries=true]"), ROOTS("hanging_roots"),
        BLOOM("pink_petals[flower_amount=3]"), STAR("azure_bluet"),
        FILM("glow_lichen[down=true]"), WEST("glow_lichen[west=true]"), EAST("glow_lichen[east=true]"),
        NORTH("glow_lichen[north=true]"), SOUTH("glow_lichen[south=true]");
        final String key;
        Rock(String key){this.key="minecraft:"+key;}
    }

    int top, opening, lintel, tint, family, variant, base, amplitude, shift;
    int waterTop, limit;
    boolean trail, apron, cliff, weathered;
    double vein;
    private double gapStart, gapEnd;
    double fine;
    long fleck;
    private long apronKey;
    private int apronX, apronZ;

    void gap(double low,double high){gapStart=max(0,low);gapEnd=max(gapStart,high);}
    void paint(int color){tint=color;}
    void reset(){
        top=FLOOR-1;
        opening=lintel=FLOOR;
        tint=waterTop=0;
        limit=CEILING;
        trail=apron=cliff=false;
        gapStart=gapEnd=0;
    }

    void sample(WonderSite site,int x,int z,double mask){
        reset();
        if(mask<=0||!site.near(x,z,0))return;
        terrain(site,x,z,mask);
        // A few tapering spurs carry the local deposits out into the surrounding valleys.
        double r=hypot(x-site.x(),z-site.z())/site.radius();
        if(r<1 && family!=6 && top<113 && r>.32 && opening==lintel) {
            double fan=WonderSite.smooth(.32,.54,r)*WonderSite.smooth(1,.81,r);
            double erosion=WonderSite.noise(site.key()^5701,x*.019,z*.019);
            int toe=(int)round(61+mask*fan*(16+15*erosion+6*fine+3*vein));
            if(toe>top && toe>=64){top=toe;apron=true;tint=0;}
        }
        if(site.exposedStream() && mask==1 && r<.91)stream(site,x,z);
        WonderHaven haven=site.haven();
        if(haven!=null && mask==1)haven.sculpt(this,x,z);
        if(apron){apronKey=site.key();apronX=x;apronZ=z;}
    }

    int bed(){return opening<lintel?opening-1:top;}

    void exposure(int a,int b,int c,int d){
        // Keep soil in ledges and runnels, not on the exposed lip of every stair.
        int low=min(min(a,b),min(c,d));
        int high=max(max(a,b),max(c,d));
        cliff=top-low>=3 || high-low>=4 && top>low && vein<.45;
    }

    /** Give the split karst a single continuous watercourse, even beneath rock roofs.
     * The spring and the lower tarn narrow to a closed shoreline before the foothills. */
    private void stream(WonderSite site,int x,int z){
        double dx=(x-site.x())/(double)site.radius(),dz=(z-site.z())/(double)site.radius();
        double u=dx*site.cos()+dz*site.sin(),v=dz*site.cos()-dx*site.sin();
        double n=WonderSite.noise(site.key(),dx*6,dz*6);
        // The river and both vaults share one noise-warped centreline.
        double t=WonderWilds.riverChannel(u,v,n,fine);
        double width=.037+.007*sin(17*u)+.052*WonderSite.smooth(.41,.68,abs(u));
        double bank=(width-hypot(max(0,abs(u)-.68),t))*site.radius();
        if(bank< -12)return;
        int level=74;
        int floor=level-(int)ceil(min(5,bank*.39));
        int prior=bed();
        boolean roof=opening<lintel && lintel>level+4;
        if(bank>0){
            waterTop=level;
        }else{
            floor=max(floor,min(level+14,prior));
            floor=(int)round(floor+(prior-floor)*WonderSite.smooth(-3,-12,bank));
        }
        if(roof && floor+1<lintel){
            opening=floor+1;
        }else if(bank>0||top<floor){
            top=floor;
            if(bank>0)limit=floor;
            opening=lintel=FLOOR;
        }else if(!roof && opening<lintel && prior<floor){
            opening=lintel=FLOOR;
        }
    }

    private void terrain(WonderSite site,int x,int z,double mask){
        double dx=(x-site.x())/(double)site.radius(), dz=(z-site.z())/(double)site.radius();
        double r2=dx*dx+dz*dz;

        int id=site.index();
        weathered=site.weathered();
        family=id/8;
        variant=id%8;
        long seed=site.key();
        double u=dx*site.cos()+dz*site.sin(),v=dz*site.cos()-dx*site.sin();
        double n=WonderSite.noise(seed,dx*6,dz*6);
        fine=WonderSite.noise(seed^76543,dx*27,dz*27);
        fleck=WonderSite.hash(seed,x,z);
        base=site.base();
        amplitude=site.height();
        vein=WonderSite.noise(seed^0xbeefL,x*.049,z*.049)+.43*WonderSite.noise(seed^125,x*.146,z*.146);
        shift=(int)floor(9*n+3.1*fine+7*v+3.7*sin(11*u+3*v)+2.4*vein);
        if(r2>=1)return;
        // The rock arches already warp their ridge and both mouths together.
        double amount=id==37&&weathered?.009:id==34||id==53||id==55||family==3?0:family==5?.003:family==7?.001:family==6||id==37?.010:.033;
        if(amount!=0){
            u+=amount*(n+.29*fine);
            v+=amount*(WonderSite.noise(seed^1597,dx*5,dz*5)+.21*fine);
        }
        double h=id<32 ? WonderMassifs.shape(id,u,v,n,fine,this) : WonderWilds.shape(id,u,v,n,fine,this);
        if(!(h>.004))return;
        // The foothills dissolve unevenly into the unmodified landscape.
        double toe=WonderSite.noise(seed^8041,dx*3.25,dz*3.25);
        double rough=.052*toe+.028*n+.010*fine;
        double edge=sqrt(r2)+rough;
        double envelope=mask*(1-WonderSite.smooth(.79,.995,max(sqrt(r2),edge)));
        if(family!=3 && family!=6 && gapEnd==0 && tint!=7 && tint!=9 && tint<10){
            double t=1-WonderSite.smooth(.08,.38,h);
            h=max(0,h+t*(rough*.69+fine*.012-.015));
            if(h<.005)return;
        }
        // Let erosion break up broad slopes without narrowing roots or the supports of arches.
        if(gapEnd==0 && family!=3 && family!=5 && family!=6 && family!=7 && tint==0) {
            double ridged=.38-abs(fine+.27*vein);
            h+=WonderSite.smooth(.015,.18,h)*(.043*ridged+.011*vein);
        }
        double grain=family==5||family==7?.003:.018;
        h=max(0,min(1.11,h*(1+grain*fine)));
        int datum=base;
        if(family!=3 && family!=6 && h<.09 && gapEnd==0 && tint<7)
            datum=min(base,61+(int)round(175*h));
        top=min(CEILING,(int)round(61+(datum-61+h*amplitude)*envelope));
        if(top<64){reset();return;}
        if(gapEnd>gapStart){
            // Coast openings leave the tide line to the original water and beach.
            double sill=family==6?0:base-61;
            opening=(int)round(61+(sill+gapStart*amplitude)*envelope);
            lintel=min(top,(int)round(61+(base-61+gapEnd*amplitude)*envelope));
            // The last one or two voxels of a shelf can quantize into a detached flake
            // where the outer envelope meets sea level. Merge these shallow hollows into the talus.
            if(weathered && id==37 && (lintel-opening<4 || top-lintel<2))
                opening=lintel=FLOOR;
        }

    }

    boolean solid(int y){return y>=FLOOR && y<=top && (y<opening||y>=lintel);}
    double union(double value,int y){
        if((waterTop>0 && y>=opening && y<lintel)||(y>limit && y<=CEILING))return min(value,-1.);
        return solid(y)?max(value,.45):value;
    }

    Rock material(int y){
        if(!solid(y))return Rock.AIR;
        int depth=(y<opening?opening-1:top)-y;
        int k=y+shift;
        // Tilt the bedding, break it at faults and vary the spacing between layers.
        int grain=(int)((fleck ^ ((long)y*0x9e3779b97f4a7c15L))>>>60);
        int band=floorMod(k+(int)(shift*.34+vein*4)+(grain==1?2:0),53);
        boolean red=WonderApproach.red(family,variant);
        if(apron && depth==0 && !cliff && WonderApproach.bare(family)){
            if(family==0 && !trail && waterTop==0 && vein+.45*fine>.52)return Rock.SNOW;
            if(!red && (trail || waterTop>0))return family==1?Rock.TUFF:Rock.GREY;
            return WonderApproach.rock(WonderApproach.stone(family,variant,apronKey,apronX,y,apronZ,0));
        }
        if(family==3 && red && (cliff || depth>1 || y>base+31)){
            // Lenticular beds fade sideways into the surrounding sandstone.
            int bed=floorMod(k+2*(int)vein,47);
            if(bed<3 && fine+.6*vein>.22)return Rock.OCHRE;
            if(bed<11+4*fine || bed>=37 && vein<.21)return vein<-.22?Rock.BROWN:Rock.RED;
            if(bed<15 && vein>.08 || bed>=29 && fine>.49)return Rock.GRANITE;
            return vein+.46*fine>.26?Rock.RUST:Rock.RED;
        }
        if(!apron && (family==3 || family==6 && (variant==5||variant==7)) && depth>2){
            if(band<4 && vein+.4*fine>.015)return Rock.GREY;
            if(band>=28 && band<36 && fine<.39)return vein<-.09?Rock.TUFF:Rock.STONE;
            if(band>48 && fine+vein<-.35)return Rock.SLATE;
        }
        if(cliff && depth<4 && !trail && !red && (family==4||family==6||family==3||apron&&family>=5) && tint==0){
            if(family==6 && WonderApproach.chalkCoast(variant))return vein<-.27?Rock.CHALK:Rock.WHITE;
            if(!WonderApproach.bare(family) && vein>.68&&fine>-.3)return Rock.LICHEN;
            return vein>.34?Rock.TUFF:vein<-.36?Rock.GREY:Rock.STONE;
        }
        if(weathered && !apron && family==4 && variant==5) {
            if(depth==0 && !cliff)return vein<-.29?Rock.GRASS:Rock.MOSS;
            double bedding=sin((y+shift)*.29+vein*1.7)+.45*sin(.64*y+shift);
            if(vein>.6 && bedding<.5)return Rock.LICHEN;
            if(bedding>.93)return vein<-.35?Rock.CHALK:Rock.GREY;
            if(bedding<-.54)return Rock.TUFF;
            return vein<-.38?Rock.GREY:Rock.STONE;
        }
        if(apron && (family==4 || family==5)){
            if(depth==0){
                if(trail)return grain<4?Rock.GREY:grain<7?Rock.TUFF:Rock.SOIL;
                if(waterTop>0)return grain<5?Rock.TUFF:grain<9?Rock.GREY:Rock.STONE;
                return vein<-.32?Rock.MOSS:Rock.GRASS;
            }
            if(depth<3)return Rock.SOIL;
            return vein>.38?Rock.TUFF:grain<5?Rock.GREY:Rock.STONE;
        }
        int a=k-base;
        boolean peak=a>amplitude*.62;
        if(tint==1)return vein<-.22?Rock.BLACK:grain<4?Rock.BASALT:Rock.SLATE;
        if(tint==2)return vein>.55?Rock.CHALK:Rock.WHITE;
        if(tint==3)return family==1 ? (depth<2?Rock.LAVA_ROCK:Rock.BLACK) : Rock.GRANITE;
        if(tint==4)return depth<5?Rock.SNOW:Rock.ICE;
        if(tint==6)return vein>.18 || grain==3?Rock.ICE:Rock.BLUE;
        if(tint==5 && depth<3 && !WonderApproach.bare(family))return depth==0?Rock.GRASS:Rock.MOSS;
        if(depth==0 && family==4 && a<41+vein*14
                && fine>-.60 && tint==0)return vein<-.24?Rock.MOSS:Rock.GRASS;
        Rock shale=vein>.38?Rock.TUFF:grain<4?Rock.GREY:Rock.STONE;
        return switch(family){
            case 0 -> a>amplitude*(.55+.12*vein) && depth<3?Rock.SNOW:
                    peak&&vein<-.44?Rock.ICE:band<3&&vein>0?Rock.CHALK:shale;
            case 1 -> vein<-.57?Rock.BLACK:band<7&&vein>.14?Rock.PALE:
                    vein>.16?Rock.BASALT:grain<6?Rock.TUFF:Rock.SLATE;
            case 2 -> band<3 && vein<.27 ? Rock.SALT : band<8 && vein<.52 ? Rock.SANDSTONE :
                    band<17 ? Rock.RED : band<35 ? (vein<-.21?Rock.RED:Rock.RUST):
                    band<41&&vein<.38?Rock.BROWN:vein>.42?Rock.OCHRE:Rock.RUST;
            case 3 -> {
                if(red)yield band<8?Rock.RED:band<12&&vein>.05?Rock.SANDSTONE:Rock.RUST;
                if(variant==2 || variant==6)yield band<19?shale:vein>.28?Rock.TUFF:Rock.SLATE;
                yield vein>.69?Rock.CHALK:shale;
            }
            case 4 -> depth<2 || band<5&&fine>.42?Rock.MOSS:vein<-.39?Rock.CHALK:shale;
            case 5 -> {
                // Cavities beneath the crown retain a mossy root terrace under them.
                if(weathered && tint!=0 && y<opening && y>base+6 && depth<6)
                    yield vein<-.42?Rock.MOSS:variant==4?Rock.BIRCH:Rock.OAK;
                if(weathered && tint==8 && y>=lintel && y-lintel<5+vein*3)
                    yield variant==4?Rock.BIRCH:vein>.21?Rock.BARK:Rock.OAK;
                if(tint==0 || y<opening||y<=base+5)yield depth<2?(fine>0?Rock.GRASS:Rock.MOSS):Rock.SOIL;
                boolean canopy=tint==7 || y>base+(top-base)*.68;
                if(!canopy && weathered){
                    double seam=vein+.23*sin(.11*y+shift*.076)+.13*cos(.043*y+vein*4);
                    yield seam>.66?Rock.BARK:variant==4?Rock.BIRCH:seam<-.29?Rock.FIR:Rock.OAK;
                }
                if(!canopy)yield variant==4?Rock.BIRCH:(fleck&7)==0?Rock.BARK:variant%2==0?Rock.OAK:Rock.FIR;
                if(depth==0 || (depth<3&&vein>.33) || y==lintel){
                    if(variant==4)yield vein<-.73?Rock.FLOWER:Rock.PINK;
                    if(variant==2&&vein>.09)yield Rock.FLOWER;
                    if(variant==3||variant==6)yield Rock.NEEDLES;
                    yield (vein<-.22||fine<-.15)?Rock.SHADE:Rock.LEAF;
                }
                yield variant==4?Rock.ROSE:Rock.MOSS;
            }
            case 6 -> WonderApproach.chalkCoast(variant)?
                    vein<-.39?Rock.GREY:vein<.28?Rock.CHALK:Rock.WHITE:
                    vein<-.35?shale:vein<.18?Rock.TUFF:Rock.BASALT;
            default -> {
                if(tint==0||y<opening)yield depth<2?(fine>.38?Rock.MOSS:Rock.TUFF):Rock.SLATE;
                if(depth<2&&(fleck&127)==0)yield Rock.LIGHT;
                if(tint==11)yield depth<2?Rock.WHITE:Rock.CHALK;
                if(tint==12)yield depth<3?Rock.BLUE:Rock.ICE;
                if(tint==13)yield depth<2?Rock.GREEN:Rock.CYAN;
                if(tint==14)yield depth<2?Rock.ROSE:Rock.GRANITE;
                yield depth<3||vein>.24?Rock.VIOLET:vein<-.32?Rock.OBSIDIAN:Rock.SLATE;
            }
        };
    }
}

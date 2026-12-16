package com.yourname.radaraddon.worldgen.continent;

import static java.lang.Math.*;

/** Reused by the 4x4 density cell, the surface pass and the offline survey. Elevations
 * are inclusive block Y. A window only omits the new rock, never digs into the base map. */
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
        PALE("smooth_basalt"), MUD("mud"), SANDSTONE("sandstone"), SAND("sand"), WATER("water");
        final String key;
        Rock(String key){this.key="minecraft:"+key;}
    }

    int top, opening, lintel, tint, family, variant, base, amplitude, shift;
    private double gapStart, gapEnd;
    double fine;
    long fleck;

    void gap(double low,double high){gapStart=max(0,low);gapEnd=max(gapStart,high);}
    void paint(int color){tint=color;}
    void reset(){
        top=FLOOR-1;
        opening=lintel=FLOOR;
        tint=0;
        gapStart=gapEnd=0;
    }

    void sample(WonderSite site,int x,int z,double mask){
        reset();
        double dx=(x-site.x())/(double)site.radius(), dz=(z-site.z())/(double)site.radius();
        double r2=dx*dx+dz*dz;
        if(r2>=1 || mask<=0)return;
        int id=site.index();
        family=id/8;
        variant=id%8;
        long seed=site.key();
        double u=dx*site.cos()+dz*site.sin(),v=dz*site.cos()-dx*site.sin();
        double n=WonderSite.noise(seed,dx*6,dz*6);
        fine=WonderSite.noise(seed^76543,dx*27,dz*27);
        double amount=family==5?.003:family==7?.001:family==3||family==6||id==37?.009:.029;
        u+=amount*(n+.29*fine);
        v+=amount*(WonderSite.noise(seed^1597,dx*5,dz*5)+.21*fine);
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
        double grain=family==5||family==7?.003:.015;
        h=max(0,min(1.11,h*(1+grain*fine)));
        base=site.base();
        amplitude=site.height();
        int datum=base;
        if(family!=3 && family!=6 && h<.09 && gapEnd==0 && tint<7)
            datum=min(base,61+(int)round(175*h));
        top=min(CEILING,(int)round(61+(datum-61+h*amplitude)*envelope));
        if(top<64){reset();return;}
        if(gapEnd>gapStart){
            opening=(int)round(61+(base-61+gapStart*amplitude)*envelope);
            lintel=min(top,(int)round(61+(base-61+gapEnd*amplitude)*envelope));
        }
        fleck=WonderSite.hash(seed,x,z);
        shift=(int)floor(6*n+1.7*fine+5*v+2.4*sin(11*u+3*v));
    }

    boolean solid(int y){return y>=FLOOR && y<=top && (y<opening||y>=lintel);}
    double union(double value,int y){return solid(y)?max(value,.45):value;}

    Rock material(int y){
        if(!solid(y))return Rock.AIR;
        int depth=(y<opening?opening-1:top)-y;
        int k=y+shift;
        int band=floorMod(k,37);
        int a=k-base;
        boolean peak=a>amplitude*.62;
        if(tint==1)return band<3?Rock.BLACK:Rock.SLATE;
        if(tint==2)return band<6?Rock.CHALK:Rock.WHITE;
        if(tint==3)return family==1 ? (depth<2?Rock.LAVA_ROCK:Rock.BLACK) : Rock.GRANITE;
        if(tint==4)return depth<5?Rock.SNOW:Rock.ICE;
        if(tint==6)return band<5?Rock.ICE:Rock.BLUE;
        if(tint==5 && depth<3)return depth==0?Rock.GRASS:Rock.MOSS;
        return switch(family){
            case 0 -> (a>amplitude*.52 && (depth<3 || band<6))?Rock.SNOW:
                    peak&&band>19?Rock.ICE:band==4?Rock.WHITE:band<13?Rock.GREY:Rock.STONE;
            case 1 -> band==0&&a>25?Rock.BLACK:band<7?Rock.PALE:band<20?Rock.BASALT:Rock.SLATE;
            case 2 -> switch(band/3){
                case 0,8 -> Rock.SALT;
                case 1,6 -> Rock.SUN;
                case 3,4,9 -> Rock.RUST;
                case 5,10 -> Rock.RED;
                case 11 -> Rock.BROWN;
                default -> Rock.OCHRE;
            };
            case 3 -> {
                if(variant==1 || variant==5)yield band<8?Rock.RED:band<12?Rock.SANDSTONE:Rock.RUST;
                if(variant==2 || variant==6)yield band<12?Rock.GREY:band<14?Rock.WHITE:Rock.SLATE;
                yield depth<2&&fine>-.42?Rock.MOSS:band<6?Rock.WHITE:band<12?Rock.TUFF:Rock.STONE;
            }
            case 4 -> depth<2||band<3&&fine>.27 ? Rock.MOSS : band<11?Rock.TUFF:band<18?Rock.CHALK:Rock.GREY;
            case 5 -> {
                // Cavities beneath the crown retain a mossy root terrace under them.
                if(tint==0 || y<opening||y<=base+5)yield depth<2?(fine>0?Rock.GRASS:Rock.MOSS):Rock.SOIL;
                boolean canopy=tint==7 || y>base+(top-base)*.68;
                if(!canopy)yield variant==4?Rock.BIRCH:(fleck&7)==0?Rock.BARK:variant%2==0?Rock.OAK:Rock.FIR;
                if(depth==0 && (fleck&7)==0)yield variant==2||variant==4?Rock.FLOWER:Rock.LEAF;
                yield variant==4&&depth<6?Rock.ROSE:Rock.MOSS;
            }
            case 6 -> variant==0||variant==3||variant==6?
                    depth==0&&fine>-.2?Rock.GRASS:band<6?Rock.CHALK:Rock.WHITE:
                    depth==0&&fine>0?Rock.MOSS:band<7?Rock.GREY:band<10?Rock.WHITE:Rock.BASALT;
            default -> {
                if(tint==0||y<opening)yield depth<2?(fine>.38?Rock.MOSS:Rock.TUFF):Rock.SLATE;
                if(depth<2&&(fleck&127)==0)yield Rock.LIGHT;
                if(tint==11)yield depth<2?Rock.WHITE:Rock.CHALK;
                if(tint==12)yield depth<3?Rock.BLUE:Rock.ICE;
                if(tint==13)yield depth<2?Rock.GREEN:Rock.CYAN;
                if(tint==14)yield depth<2?Rock.ROSE:Rock.GRANITE;
                yield depth<3||band<4?Rock.VIOLET:Rock.OBSIDIAN;
            }
        };
    }
}

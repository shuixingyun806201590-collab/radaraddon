package com.yourname.radaraddon.worldgen.continent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Map;
import java.util.WeakHashMap;

import static com.yourname.radaraddon.worldgen.continent.WonderSite.*;
import static java.lang.Math.*;

/** Pick anchors from the finished guide, never from the order terrain happens to be visited.
 * The index holds no reference to its owning guide, world, chunks, or server. */
public final class WonderLayout {
    /** Broad phase uses the same immutable sites as worldgen, never asks for chunks. */
    public static double corridor(net.minecraft.server.level.ServerLevel l,double x,double z,double dx,double dz){
        if(l==null || l.dimension()!=net.minecraft.world.level.Level.OVERWORLD || !l.getServer().isSameThread())return 0;
        var snap=com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot.capture(l.getServer(),l.getSeed());
        if(snap==null || snap.guide()==null || snap.guide().version<3)return 0;
        double n=Math.hypot(dx,dz);
        if(n<.001)return 0;
        var layout=forGuide(snap.guide());
        double high=0;
        for(int d=0;d<=896;d+=64){
            double px=x+d*dx/n,pz=z+d*dz/n;
            int sx=(int)Math.floor(px),sz=(int)Math.floor(pz);
            if(snap.guide().v9()) high=Math.max(high,snap.guide().trunks().clearance(sx,sz,32)+49.0);
            var site=layout.at(sx,sz,72);
            if(site!=null && Math.hypot(site.x()-px,site.z()-pz)<=site.radius()+64)
                high=Math.max(high,Math.min(WonderColumn.CEILING,site.base()+site.height()+36)+48);
        }
        return high;
    }

    /** Returns the immutable wonder layout for an Overworld with an active continent guide (v3+), or null. Never loads chunks. */
    public static WonderLayout forLevel(net.minecraft.server.level.ServerLevel l){
        if(l==null || l.dimension()!=net.minecraft.world.level.Level.OVERWORLD || !l.getServer().isSameThread())return null;
        var snap=com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot.capture(l.getServer(),l.getSeed());
        if(snap==null || snap.guide()==null || snap.guide().version<3)return null;
        return forGuide(snap.guide());
    }

    /** True when chunk (cx, cz) overlaps any continent wonder massif (plus margin blocks). Never loads chunks. */
    public boolean overlapsChunk(int cx,int cz,int margin){
        int x=(cx<<4)+8,z=(cz<<4)+8;
        return at(x,z,Math.max(0,margin)+12)!=null;
    }

    /** Immutable landform cores, sampled off-thread by the campaign survey. */
    public static java.util.function.BiPredicate<Integer,Integer> difficult(ContinentGuide guide){
        if(guide==null || guide.version<3)return (x,z)->false;
        var layout=forGuide(guide);
        return (x,z)->{
            var s=layout.at(x,z,0);
            return s!=null && Math.hypot(s.x()-x,s.z()-z)<s.radius()*.8;
        };
    }
    static final int CELL=1344;
    private static final Map<ContinentGuide,WonderLayout> INDEX=new WeakHashMap<>();
    static synchronized WonderLayout forGuide(ContinentGuide g){
        return INDEX.computeIfAbsent(g,WonderLayout::new);
    }
    private final int minX,minZ,nx,nz;
    private final WonderSite[] cells;
    private final WonderVantage[] vantages;
    WonderVantage vantage(WonderSite s) {
        return vantages[(floorDiv(s.z(),CELL)-minZ)*nx+floorDiv(s.x(),CELL)-minX];
    }
    private record Plot(int x,int z,long seed,double coast,double erosion,double wet,double cold,int slot){}

    private WonderLayout(ContinentGuide g){this(g,g.v9());}
    WonderLayout(ContinentGuide g,boolean bounded){
        minX=floorDiv((int)floor(g.x0),CELL);
        minZ=floorDiv((int)floor(g.z0),CELL);
        nx=1+floorDiv((int)ceil(g.x0+g.nx*g.cell),CELL)-minX;
        nz=1+floorDiv((int)ceil(g.z0+g.nz*g.cell),CELL)-minZ;
        cells=new WonderSite[nx*nz];
        vantages=new WonderVantage[cells.length];
        // The first, waterless guide used for surveying the rivers must not depend on them.
        if(g.version<3||!g.hasWater())return;
        var plots=new ArrayList<Plot>();
        double[] buf=new double[6];
        for(int iz=0;iz<nz;iz++)for(int ix=0;ix<nx;ix++){
            int ax=minX+ix,az=minZ+iz;
            long k=hash(g.seed^0xc36b012a5aeb7815L,ax,az);
            for(int j=0;j<4;j++){
                long draw=hash(k,j,565);
                int x=ax*CELL+CELL/2+floorMod(draw,549)-274;
                int z=az*CELL+CELL/2+floorMod(draw>>>14,549)-274;
                double coast=g.coast(x,z);
                if(coast<24||g.erosion(x,z)>.56||g.water(x,z,buf))continue;
                // Keep the central mass intact. Smaller streams near the perimeter
                // are handled per column, including those between these sample points.
                boolean clear=true;
                for(int b=-2;b<=2&&clear;b++)for(int a=-2;a<=2;a++){
                    if(a*a+b*b>5)continue;
                    if(g.water(x+65*a,z+65*b,buf)&&buf[0]<.7*buf[3]){clear=false;break;}
                }
                if(!clear)continue;
                plots.add(new Plot(x,z,k,coast,g.erosion(x,z),g.vegBias(x,z),g.tempBias(x,z),iz*nx+ix));
                break;
            }
        }
        // Allocate scarce terrain (coastal, dry, alpine) first. Each round exhausts
        // a family's eight designs before it draws a duplicate. Stop on unsuitable land.
        plots.sort(Comparator.comparingLong(Plot::seed));
        int[] order={6,0,2,5,4,3,1,7};
        int[] used=new int[8];
        int budget=min(plots.size(),bounded ? 64 : max(64,(int)round(plots.size()*.70)));
        for(int pass=0;pass<plots.size()&&budget>0;pass++){
            boolean progress=false;
            for(int family:order){
                if(budget<=0)break;
                int sequence=used[family];
                if(bounded && sequence>=8)continue;
                long salt=hash(g.seed,family,675);
                int variant=floorMod((int)salt+sequence*((int)(salt>>>32)|1),8);
                int id=8*family+variant;
                Plot best=null;
                double high=-Double.MAX_VALUE;
                for(Plot p:plots){
                    if(cells[p.slot]!=null)continue;
                    if(family==6?p.coast>460:p.coast<355)continue;
                    // Keep giant tree trunks and arched openings clear of mountain spines.
                    if((family==3||family==5||family==7)&&p.erosion<.12)continue;
                    double fit=switch(family){
                        case 0 -> -p.cold-p.erosion;
                        case 2 -> -p.wet+.2*p.cold;
                        case 4,5 -> p.wet-.3*abs(p.erosion-.31);
                        case 6 -> -abs(p.coast-82)/145.;
                        case 1,7 -> -.25*p.erosion;
                        default -> 0;
                    };
                    double score=fit+rand(hash(p.seed,id,pass))*.44;
                    if(score>high){high=score;best=p;}
                }
                if(best==null)continue;
                int x=best.x,z=best.z;
                long key=hash(best.seed,id,726);
                double angle=rand(key)*2*PI;
                if(family==6){
                    // Local positive Z faces the sea. Move seaward, only within this cell.
                    double dx=g.coast(x+60,z)-g.coast(x-60,z);
                    double dz=g.coast(x,z+60)-g.coast(x,z-60);
                    angle=atan2(dx,-dz);
                    for(int k=0;k<12 && g.coast(x,z)>85;k++){
                        int px=x-(int)round(18*sin(angle)),pz=z+(int)round(18*cos(angle));
                        if(abs(floorMod(px,CELL)-CELL/2)>298||abs(floorMod(pz,CELL)-CELL/2)>298
                                ||g.coast(px,pz)<20||g.water(px,pz,buf))break;
                        x=px;z=pz;
                    }
                }
                cells[best.slot]=WonderHaven.attach(WonderSite.create(id,x,z,key,angle),g);
                if(g.version<4)cells[best.slot]=cells[best.slot].legacy();
                used[family]++;budget--;progress=true;
            }
            if(!progress)break;
        }
        // Select viewing points only after all neighbouring sites are known.
        // The owner of the anchor has to match the owner queried during placement.
        if(g.v9()) for(int i=0;i<cells.length;i++) if(cells[i]!=null)
            vantages[i]=WonderVantage.choose(g,cells[i],this);
    }
    /** Inclusive tile bounds, including the mesh's shared edge samples. No site list or per-point work. */
    boolean intersects(int x0,int z0,int x1,int z1){
        int firstX=max(0,floorDiv(x0,CELL)-minX), lastX=min(nx-1,floorDiv(x1,CELL)-minX);
        int firstZ=max(0,floorDiv(z0,CELL)-minZ), lastZ=min(nz-1,floorDiv(z1,CELL)-minZ);
        for(int j=firstZ;j<=lastZ;j++)for(int i=firstX;i<=lastX;i++){
            WonderSite s=cells[j*nx+i];
            if(s!=null && s.x()+s.radius()>=x0 && s.x()-s.radius()<=x1
                    && s.z()+s.radius()>=z0 && s.z()-s.radius()<=z1)return true;
        }
        return false;
    }
    int size(){ return cells.length; }
    WonderSite site(int i){ return cells[i]; }
    WonderSite at(int x,int z,int pad){
        int ix=floorDiv(x,CELL)-minX,iz=floorDiv(z,CELL)-minZ;
        if(pad>30){
            WonderSite best=null;
            double edge=Double.POSITIVE_INFINITY;
            for(int j=max(0,iz-1);j<=min(iz+1,nz-1);j++)for(int i=max(0,ix-1);i<=min(ix+1,nx-1);i++){
                WonderSite s=cells[j*nx+i];
                if(s==null || !s.near(x,z,pad))continue;
                double d=hypot(x-s.x(),z-s.z())-s.radius();
                if(d<edge){best=s;edge=d;}
            }
            return best;
        }
        if(ix<0||ix>=nx||iz<0||iz>=nz)return null;
        WonderSite p=cells[iz*nx+ix];
        return p!=null && p.near(x,z,pad)?p:null;
    }
    static double bank(boolean wet,double[] water){
        if(!wet)return 1;
        // A hard exclusion up to at least eight dry blocks, with a continuous transition.
        double start=min(water[3]*.55,max(8,water[3]*.28));
        return smooth(start,water[3],water[0]);
    }
}

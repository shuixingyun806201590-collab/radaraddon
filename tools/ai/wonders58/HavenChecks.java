package com.yourname.radaraddon.worldgen.continent;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import static java.lang.Math.*;

public final class HavenChecks {
    static int failed,wet,under,crossings,trials,access;
    static void check(boolean condition,String reason){
        if(!condition && failed++<12)System.out.println(reason);
    }
    static void liquid(WonderSite site){
        WonderHaven h=site.haven();
        boolean cave=site.exposedStream();
        int n=cave?2*site.radius()+3:250;
        int[] levels=new int[n*n],floor=new int[n*n],queue=new int[n*n];
        int i0=-1,count=0;
        var c=new WonderColumn();
        int nroof=0;
        for(int z=0;z<n;z++)for(int x=0;x<n;x++){
            int u=x-95,v=z-99;
            int bx=cave?x-n/2:h.wx(u,v),bz=cave?z-n/2:h.wz(u,v);
            c.sample(site,bx,bz,1);
            int i=z*n+x;
            floor[i]=c.bed();levels[i]=c.waterTop;
            if(c.waterTop>0){
                if(c.lintel>c.opening)nroof++;
                if(i0<0)i0=i;
                count++;
                if(c.bed()>=c.waterTop||!c.solid(c.bed())||c.solid(c.waterTop)||c.union(.8,c.waterTop)>=0)
                    check(false,"bad cut "+site.index()+" "+u+","+v+" "+c.bed()+".."+c.waterTop);
            }
            if(!cave){
                var bp=WonderBlueprint.get(h.kind);
                if(abs(u)<=bp.radiusX() && abs(v)<=bp.radiusZ() && bp.block(u,0,v)!=null
                        && !(h.kind==3&&v>=30) && c.top!=h.y)
                    check(false,"ground "+(site.index()+1)+" "+u+","+v+" top "+c.top+" expected "+h.y);
            }
        }
        if(h!=null&&h.kind==4){check(count==0,"pond in ruins");return;}
        check(count>2000,"small water");
        if(cave)check(nroof>150,"missing cavern");
        boolean[] seen=new boolean[n*n];
        int end=0;
        int[] delta={1,n,-1,-n};
        queue[end++]=i0;seen[i0]=true;
        for(int k=0;k<end;k++){
            int i=queue[k];
            for(int a:delta){
                int j=i+a;
                if(levels[j]==0 && floor[j]<levels[i])
                    check(false,"leak "+(site.index()+1)+" "+(i%n-95)+","+(i/n-99)+" "+levels[i]+">"+floor[j]+" delta "+a);
                if(levels[j]==0 || seen[j] || max(floor[i],floor[j])>=min(levels[i],levels[j]))continue;
                seen[j]=true;queue[end++]=j;
            }
        }
        check(end==count,"disconnected "+(site.index()+1)+" "+end+" of "+count);
        wet+=count;under+=nroof;trials++;
    }
    static Map<Long,String> paint(WonderSite site,boolean split){
        var h=site.haven();
        int x0=(h.x-128)&~15,z0=(h.z-128)&~15;
        Map<Long,String> out=new HashMap<>();
        int step=split?16:256;
        for(int z=z0+256-step;z>=z0;z-=step)for(int x=x0+256-step;x>=x0;x-=step){
            int X=x,Z=z;
            new WonderDecor(site,null,x,z,step,step,(bx,y,bz,key)->{
                if(bx<X||bz<Z||bx>=X+step||bz>=Z+step)throw new AssertionError("outside chunk");
                out.putIfAbsent(((long)(bx-x0)<<24)|((long)(bz-z0)<<12)|y,key);
            }).draw();
        }
        return out;
    }
    public record Probe(int id,int x,int y,int z,String block) {}
    private static void probe(List<Probe> out,WonderSite site,ContinentGuide guide,int a,int b,boolean water){
        var h=site.haven();
        int x=h==null?site.x():h.wx(a,b), z=h==null?site.z():h.wz(a,b);
        var c=new WonderColumn();
        c.sample(site,x,z,1);
        if(water){
            if(c.waterTop==0)throw new AssertionError("missing source at "+x+","+z);
            out.add(new Probe(site.index()+1,x,c.waterTop,z,"water"));
        }else{
            var top=new TreeMap<Integer,String>();
            new WonderDecor(site,guide,x,z,1,1,(bx,y,bz,name)->top.putIfAbsent(y,name)).draw();
            if(top.isEmpty()||top.lastKey()<=c.top)throw new AssertionError("expected a roof or deck");
            out.add(new Probe(site.index()+1,x,top.lastKey(),z,top.lastEntry().getValue()));
        }
    }
    public static List<Probe> probes(ContinentGuide guide){
        var layout=WonderLayout.forGuide(guide);
        var out=new ArrayList<Probe>();
        int size=WonderLayout.CELL;
        for(int x=floorDiv((int)guide.x0,size)*size;x<=guide.x0+guide.nx*guide.cell;x+=size)
            for(int z=floorDiv((int)guide.z0,size)*size;z<=guide.z0+guide.nz*guide.cell;z+=size){
                var site=layout.at(x+size/2,z+size/2,size/2);
                if(site==null)continue;
                if(site.exposedStream())probe(out,site,guide,0,0,true);
                var h=site.haven();
                if(h==null)continue;
                var bp=WonderBlueprint.get(h.kind);
                outer:for(int j=bp.height();j>0;j--)for(int v=-bp.radiusZ();v<=bp.radiusZ();v++)
                    for(int u=-bp.radiusX();u<=bp.radiusX();u++)if(bp.block(u,j,v)!=null){
                        probe(out,site,guide,u,v,false);
                        break outer;
                    }
                if(h.kind==4)continue;
                int center=h.kind==3?68:75;
                probe(out,site,guide,center,36,false);
                probe(out,site,guide,center,36,true);
                if(h.kind==3){
                    probe(out,site,guide,center,-46,true);
                    probe(out,site,guide,center,-23,true);
                }
            }
        return out;
    }
    // Blending a dry abbey terrace may change the floor but must leave the arch above it open.
    static void terrace(WonderHaven h){
        var c=new WonderColumn();
        c.top=214;c.opening=72;c.lintel=158;
        h.sculpt(c,h.wx(0,-30),h.wz(0,-30));
        check(c.opening>72&&c.opening<120&&c.lintel==158&&c.top==214&&!c.solid(131),
                "terrace filled an arch");
    }
    public static void main(String[] args)throws Exception{
        int extra=Integer.parseInt(args[0]);
        for(int trial=0;trial<=extra;trial++)for(int id=0;id<64;id++){
            if(WonderHaven.type(id)==0&&id!=34)continue;
            long k=trial==0?WonderSite.hash(564317,73,id):WonderSite.hash(725,trial,id);
            WonderSite site=WonderHaven.attach(WonderSite.create(id,0,0,k,trial*.97),null);
            if(id==24||id==28)terrace(site.haven());
            liquid(site);
            if(trial==0&&site.haven()!=null){
                check(paint(site,true).equals(paint(site,false)),"decoration seams "+id);
                crossings++;
            }
        }
        for(int j=1;j<args.length;j++)try(var in=new DataInputStream(new BufferedInputStream(Files.newInputStream(Path.of(args[j]))))){
            var guide=ContinentGuide.read(in);
            var layout=WonderLayout.forGuide(guide);
            int[] kinds=new int[5];int streams=0;
            int size=WonderLayout.CELL;
            for(int x=floorDiv((int)guide.x0,size)*size;x<=guide.x0+guide.nx*guide.cell;x+=size)
                for(int z=floorDiv((int)guide.z0,size)*size;z<=guide.z0+guide.nz*guide.cell;z+=size){
                    var site=layout.at(x+size/2,z+size/2,size/2);
                    if(site==null)continue;
                    kinds[site.haven()==null?0:site.haven().kind]++;
                    if(site.exposedStream())streams++;
                    if(site.haven()!=null||site.exposedStream())liquid(site.exposedStream()?
                            new WonderSite(site.index(),0,0,site.radius(),site.height(),site.base(),site.key(),site.cos(),site.sin(),null,true):site);
                }
            System.out.println("seed="+guide.seed+" wilderness,keep,abbey,hamlet,ruin="+Arrays.toString(kinds)+" caves="+streams);
        }
        System.out.println("WET trials="+trials+" columns="+wet+" covered="+under+" reverse-tiled="+crossings+" failures="+failed);
        if(failed>0)throw new AssertionError("water or support");
    }
}
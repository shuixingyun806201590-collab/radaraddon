"""Research prototype (BLAST-3 follow-up, user 10-28 "有没有更好的方案 不依赖射线计算的新技术").

Same fixture world as the destruction tests: dirt over stone, an iron-walled room; he(18) and he(30) warheads hit the surface,
inside the room and buried. Three ways to get each blast's dose field:
  R  production: DestructionJob.step's ray phase (WeaponDestructionService.sample per voxel).
  A  the identical ray model on a dense per-blast block array (A3: buffers reused across blasts). Must be bit-identical to R.
  B  ray-free radial propagation: every cell inside the reach once, in distance order, energy from its parent one block back
     toward the centre (air 0.65/block, solids hardness + shield), dose = the ray model's flux-integrated 48(E-h) with its
     per-ray cap times the rays a cell at that distance receives. Compared by the set of blocks it would break.
Second pass reads blocks from a prebuilt array standing in for reading 16^3 chunk sections (palette lookups) directly.
Fixture timings, not game timings. 10-28 result: A/A3 identical to R and 4-8x faster with section-style reads; B 4-20x faster
for he18 but only ~4x for he30 (its work grows with the sphere volume) and breaks a different set (52-86 % overlap).
Run: python tools/ai/proto_destruction_methods.py   (about 3 minutes)
"""
import subprocess,tempfile
from pathlib import Path
import test_weapon_destruction_commit as c
from test_weapon_destruction_backlog import FIXTURES

H=r'''package com.yourname.radaraddon.destruction;
import java.util.*;import net.minecraft.core.BlockPos;import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;import net.minecraft.world.level.block.state.BlockState;
public class Proto {
 static ServerLevel level;static WeaponDestructionService service;
 static BlockState mat(double h,double t){var s=new BlockState(false);s.hardness=h;s.toughness=t;return s;}
 static final BlockState DIRT=mat(.5,1.5),STONE=mat(1.5,6),IRON=mat(3,19);
 static void world(){
  WeaponDestructionService.stop(new net.minecraftforge.event.server.ServerStoppedEvent());
  level=new ServerLevel();service=WeaponDestructionService.get(level);
  for(int x=-60;x<=60;x++)for(int z=-60;z<=60;z++){for(int y=20;y<=55;y++)level.blocks.put(new BlockPos(x,y,z).asLong(),STONE);for(int y=56;y<=59;y++)level.blocks.put(new BlockPos(x,y,z).asLong(),DIRT);}
  // an iron-walled room east of the surface hit: walls x=6 and x=16, z=-8..8, y=60..67, roof y=68
  for(int z=-8;z<=8;z++)for(int y=60;y<=67;y++){level.blocks.put(new BlockPos(6,y,z).asLong(),IRON);level.blocks.put(new BlockPos(16,y,z).asLong(),IRON);}
  for(int x=6;x<=16;x++)for(int z=-8;z<=8;z++)level.blocks.put(new BlockPos(x,68,z).asLong(),IRON);
 }
 // ---------- R: production ray phase ----------
 static Map<Long,Double> production(Vec3 o,WarheadDestructionProfile p,long seed,long[] nanos){
  var r=new DestructionRequest(new UUID(1,seed),null,null,seed,o,Vec3.ZERO,p);
  var j=new DestructionJob(r,0);j.domains.add(DestructionDomain.terrain(level,o));
  long t0=System.nanoTime();while(j.ray<p.rays())j.step(service,level);nanos[0]=System.nanoTime()-t0;
  Map<Long,Double> out=new HashMap<>();for(var cell:j.cells.values())if(cell.dose>0)out.put(cell.ref.position(),cell.dose);
  INDEX_CLEAR(j);return out;
 }
 static void INDEX_CLEAR(DestructionJob j){try{var f=WeaponDestructionService.class.getDeclaredField("INDEX");f.setAccessible(true);((DestructionCellIndex)f.get(null)).remove(j);}catch(Exception e){throw new RuntimeException(e);}}
 // ---------- dense material grid (lazy) ----------
 static final class Grid{final int ox,oy,oz,n;final byte[] kind;final double[] h,t; // kind 0 unread, 1 empty, 2 solid, 3 fluid
  Grid(Vec3 o,int half){ox=(int)Math.floor(o.x)-half;oy=(int)Math.floor(o.y)-half;oz=(int)Math.floor(o.z)-half;n=2*half+1;kind=new byte[n*n*n];h=new double[n*n*n];t=new double[n*n*n];}
  int idx(int x,int y,int z){x-=ox;y-=oy;z-=oz;if(x<0||y<0||z<0||x>=n||y>=n||z>=n)return -1;return (x*n+y)*n+z;}
  int fetch(int i,int x,int y,int z){if(kind[i]!=0)return kind[i];
   if(SNAP!=null){int w=SNAP.at(x,y,z);if(w<0||SNAP.kind[w]==1){kind[i]=1;return 1;}kind[i]=SNAP.kind[w];h[i]=SNAP.h[w];t[i]=SNAP.t[w];return kind[i];}
   BlockState s=level.getBlockState(new BlockPos(x,y,z));
   if(s.isAir()){kind[i]=1;return 1;}if(s.fluid){kind[i]=3;h[i]=1.2;return 3;}
   t[i]=s.toughness;h[i]=DestructionMath.blastHardness(s.hardness,s.toughness);kind[i]=2;return 2;}}
 // ---------- A: same ray model, dense arrays ----------
 static Map<Long,Double> dense(Vec3 o,WarheadDestructionProfile p,long seed,long[] nanos){
  long t0=System.nanoTime();
  double power=p.power(),radius=p.radius(),maxTravel=DestructionSchedule.maxRayTravel(power,0);int rays=p.rays();
  var g=new Grid(o,(int)Math.ceil(Math.min(radius,maxTravel))+2);double[] dose=new double[g.n*g.n*g.n];
  int cap=(int)Math.ceil(radius*1.75)+8;int[] hi=new int[cap];double[] he=new double[cap],hl=new double[cap];double[] buf=new double[3];
  for(int ray=0;ray<rays;ray++){
   DestructionMath.direction(ray,rays,seed,buf);Vec3 dir=new Vec3(buf[0],buf[1],buf[2]);
   double t=0,end=radius;BlockPos s=BlockPos.containing(o.add(dir.scale(t+1e-7)));int cx=s.getX(),cy=s.getY(),cz=s.getZ(),steps=0,limit=(int)Math.ceil((end-t)*1.75)+4,nh=0;
   while(true){
    if(t>=maxTravel)break;if(t>=end-1e-8||steps>limit)break;
    double bx=DestructionMath.nextBoundary(o.x,dir.x,cx),by=DestructionMath.nextBoundary(o.y,dir.y,cy),bz=DestructionMath.nextBoundary(o.z,dir.z,cz);
    int axis=bx<=by&&bx<=bz?0:by<=bz?1:2;double next=Math.max(t,Math.min(end,Math.min(bx,Math.min(by,bz))));
    int i=g.idx(cx,cy,cz);int k=i<0?1:g.fetch(i,cx,cy,cz);
    if(k!=1&&next>t){hi[nh]=i;he[nh]=t;hl[nh]=next-t;nh++;}
    t=next;steps++;if(axis==0)cx+=dir.x>0?1:-1;else if(axis==1)cy+=dir.y>0?1:-1;else cz+=dir.z>0?1:-1;
   }
   double energy=power,previous=0;
   for(int q=0;q<nh;q++){int i=hi[q];double entry=he[q],len=hl[q];
    energy=Math.max(0,energy-Math.max(0,entry-previous)*.65);if(energy<=0)break;
    boolean fluid=g.kind[i]==3;double hh=g.h[i],tt=g.t[i];
    if(!fluid){Vec3 pp=dir.scale(entry);double d=DestructionMath.deposition(energy,hh,entry,len,rays);
     dose[i]+=DestructionMath.capRay(d*DestructionMath.noise(pp.x,pp.y,pp.z,seed),tt,power);}
    previous=Math.max(previous,entry+len);double before=energy;energy=DestructionMath.remaining(energy,0,hh,len);
    if(!fluid&&DestructionMath.holds(before,hh,tt))energy=Math.max(0,energy-DestructionMath.SHIELD*tt*len);}
  }
  nanos[0]=System.nanoTime()-t0;
  Map<Long,Double> out=new HashMap<>();
  for(int x=0;x<g.n;x++)for(int y=0;y<g.n;y++)for(int z=0;z<g.n;z++){int i=(x*g.n+y)*g.n+z;if(dose[i]>0)out.put(new BlockPos(x+g.ox,y+g.oy,z+g.oz).asLong(),dose[i]);}
  return out;
 }
 // ---------- A3: same as A, buffers reused across blasts (stamps instead of zeroing) ----------
 static int[] stamp=new int[0];static byte[] kind3=new byte[0];static double[] h3=new double[0],t3=new double[0],dose3=new double[0];static int[] touched=new int[0];static int blast;
 static Map<Long,Double> dense3(Vec3 o,WarheadDestructionProfile p,long seed,long[] nanos){
  long t0=System.nanoTime();
  double power=p.power(),radius=p.radius(),maxTravel=DestructionSchedule.maxRayTravel(power,0);int rays=p.rays();
  int half=(int)Math.ceil(Math.min(radius,maxTravel))+2,n=2*half+1,size=n*n*n;int gx=(int)Math.floor(o.x)-half,gy=(int)Math.floor(o.y)-half,gz=(int)Math.floor(o.z)-half;
  if(stamp.length<size){stamp=new int[size];kind3=new byte[size];h3=new double[size];t3=new double[size];dose3=new double[size];touched=new int[size];}
  int id=++blast,nt=0;
  int cap=(int)Math.ceil(radius*1.75)+8;int[] hi=new int[cap];double[] he=new double[cap],hl=new double[cap];double[] buf=new double[3];
  for(int ray=0;ray<rays;ray++){
   DestructionMath.direction(ray,rays,seed,buf);double dx=buf[0],dy=buf[1],dz=buf[2];Vec3 dir=new Vec3(dx,dy,dz);
   double t=0,end=radius;BlockPos s0=BlockPos.containing(o.add(dir.scale(t+1e-7)));int cx=s0.getX(),cy=s0.getY(),cz=s0.getZ(),steps=0,limit=(int)Math.ceil((end-t)*1.75)+4,nh=0;
   while(true){
    if(t>=maxTravel)break;if(t>=end-1e-8||steps>limit)break;
    double bx=DestructionMath.nextBoundary(o.x,dx,cx),by=DestructionMath.nextBoundary(o.y,dy,cy),bz=DestructionMath.nextBoundary(o.z,dz,cz);
    int axis=bx<=by&&bx<=bz?0:by<=bz?1:2;double next=Math.max(t,Math.min(end,Math.min(bx,Math.min(by,bz))));
    int lx=cx-gx,ly=cy-gy,lz=cz-gz;int k;int i=-1;
    if(lx<0||ly<0||lz<0||lx>=n||ly>=n||lz>=n)k=1;else{i=(lx*n+ly)*n+lz;
     if(stamp[i]!=id){stamp[i]=id;dose3[i]=0;int w=SNAP.at(cx,cy,cz);if(w<0||SNAP.kind[w]==1)kind3[i]=1;else{kind3[i]=SNAP.kind[w];h3[i]=SNAP.h[w];t3[i]=SNAP.t[w];}}
     k=kind3[i];}
    if(k!=1&&next>t){hi[nh]=i;he[nh]=t;hl[nh]=next-t;nh++;}
    t=next;steps++;if(axis==0)cx+=dx>0?1:-1;else if(axis==1)cy+=dy>0?1:-1;else cz+=dz>0?1:-1;
   }
   double energy=power,previous=0;
   for(int q=0;q<nh;q++){int i=hi[q];double entry=he[q],len=hl[q];
    energy=Math.max(0,energy-Math.max(0,entry-previous)*.65);if(energy<=0)break;
    boolean fluid=kind3[i]==3;double hh=h3[i],tt=t3[i];
    if(!fluid){Vec3 pp=dir.scale(entry);double d=DestructionMath.deposition(energy,hh,entry,len,rays);
     if(dose3[i]==0&&d>0)touched[nt++]=i;
     dose3[i]+=DestructionMath.capRay(d*DestructionMath.noise(pp.x,pp.y,pp.z,seed),tt,power);}
    previous=Math.max(previous,entry+len);double before=energy;energy=DestructionMath.remaining(energy,0,hh,len);
    if(!fluid&&DestructionMath.holds(before,hh,tt))energy=Math.max(0,energy-DestructionMath.SHIELD*tt*len);}
  }
  nanos[0]=System.nanoTime()-t0;
  Map<Long,Double> out=new HashMap<>();
  for(int q=0;q<nt;q++){int i=touched[q];if(dose3[i]>0){int lz=i%n,ly=(i/n)%n,lx=i/(n*n);out.put(new BlockPos(lx+gx,ly+gy,lz+gz).asLong(),dose3[i]);}}
  return out;
 }
 // ---------- B: ray-free radial propagation (offsets + parents cached per radius) ----------
 static final Map<Integer,int[][]> PLAN=new HashMap<>();
 static int[][] plan(int R){return PLAN.computeIfAbsent(R,k->{
  List<int[]> offs=new ArrayList<>();for(int x=-R;x<=R;x++)for(int y=-R;y<=R;y++)for(int z=-R;z<=R;z++)if(x*x+y*y+z*z<=R*R)offs.add(new int[]{x,y,z});
  offs.sort(Comparator.comparingInt(v->v[0]*v[0]+v[1]*v[1]+v[2]*v[2]));
  int m=offs.size(),n=2*R+1;int[] ox=new int[m],oy=new int[m],oz=new int[m],par=new int[m];int[] at=new int[n*n*n];Arrays.fill(at,-1);
  for(int q=0;q<m;q++){var v=offs.get(q);ox[q]=v[0];oy[q]=v[1];oz[q]=v[2];at[((v[0]+R)*n+v[1]+R)*n+v[2]+R]=q;}
  for(int q=1;q<m;q++){double d=Math.sqrt(ox[q]*ox[q]+oy[q]*oy[q]+oz[q]*oz[q]),f=1-1/d;
   int px=(int)Math.round(ox[q]*f),py=(int)Math.round(oy[q]*f),pz=(int)Math.round(oz[q]*f);par[q]=at[((px+R)*n+py+R)*n+pz+R];}
  return new int[][]{ox,oy,oz,par};});}
 static Map<Long,Double> radial(Vec3 o,WarheadDestructionProfile p,long seed,long[] nanos){
  long t0=System.nanoTime();
  double power=p.power(),maxTravel=Math.min(p.radius(),DestructionSchedule.maxRayTravel(power,0));int rays=p.rays();int R=(int)Math.ceil(maxTravel);
  int[][] pl=plan(R);int[] ox=pl[0],oy=pl[1],oz=pl[2],par=pl[3];int m=ox.length;
  int bx=(int)Math.floor(o.x),by=(int)Math.floor(o.y),bz=(int)Math.floor(o.z);
  var g=new Grid(o,R+1);double[] E=new double[m],kap=new double[m],dose=new double[g.n*g.n*g.n];
  double scale=Math.max(1,(power/18)*(power/18));
  for(int q=0;q<m;q++){
   double e;double dist=Math.sqrt(ox[q]*ox[q]+oy[q]*oy[q]+oz[q]*oz[q]);
   if(q==0)e=power;else{int pp=par[q];if(E[pp]<=0){E[q]=0;continue;}
    double step=dist-Math.sqrt(ox[pp]*ox[pp]+oy[pp]*oy[pp]+oz[pp]*oz[pp]);e=E[pp]-kap[pp]*step;}
   if(e<=0){E[q]=0;continue;}
   int x=bx+ox[q],y=by+oy[q],z=bz+oz[q];int i=g.idx(x,y,z);int k=g.fetch(i,x,y,z);
   if(k==1){kap[q]=.65;E[q]=e;continue;}
   double hh=g.h[i],tt=g.t[i];
   if(k==3){kap[q]=Math.max(.3,hh);E[q]=e;continue;}
   // the flux-integrated dose of the ray model (sum over the rays through a cell = 48(E-h) per unit volume), with its
   // per-ray cap 5T*scale times the rays a cell at this distance still receives
   double rel=Math.max(.25,dist*dist),n=rays/(4*Math.PI*rel),flux=e>hh?DestructionMath.CBC_DAMAGE_PER_ENERGY*(e-hh):0;
   double v=Math.min(flux,Math.max(n,0)*5*tt*scale)*DestructionMath.noise(ox[q]+.5,oy[q]+.5,oz[q]+.5,seed);
   if(v>0)dose[i]+=v;
   kap[q]=Math.max(.3,hh)+(DestructionMath.holds(e,hh,tt)?DestructionMath.SHIELD*tt:0);E[q]=e;
  }
  nanos[0]=System.nanoTime()-t0;
  Map<Long,Double> out=new HashMap<>();
  for(int x=0;x<g.n;x++)for(int y=0;y<g.n;y++)for(int z=0;z<g.n;z++){int i=(x*g.n+y)*g.n+z;if(dose[i]>0)out.put(new BlockPos(x+g.ox,y+g.oy,z+g.oz).asLong(),dose[i]);}
  return out;
 }
 /** Stand-in for reading 16^3 chunk sections directly (palette index -> material row), built once outside the timings. */
 static final class Snap{final int x0=-70,y0=10,z0=-70,nx=141,ny=110,nz=141;final byte[] kind=new byte[nx*ny*nz];final double[] h=new double[nx*ny*nz],t=new double[nx*ny*nz];
  int at(int x,int y,int z){x-=x0;y-=y0;z-=z0;if(x<0||y<0||z<0||x>=nx||y>=ny||z>=nz)return -1;return (x*ny+y)*nz+z;}
  Snap(){for(int x=0;x<nx;x++)for(int y=0;y<ny;y++)for(int z=0;z<nz;z++){int i=(x*ny+y)*nz+z;BlockState s=level.getBlockState(new BlockPos(x+x0,y+y0,z+z0));
   if(s.isAir())kind[i]=1;else{kind[i]=2;t[i]=s.toughness;h[i]=DestructionMath.blastHardness(s.hardness,s.toughness);}}}}
 static Snap SNAP;
 static double tough(long pos){var s=level.getBlockState(BlockPos.of(pos));return s.toughness;}
 static Set<Long> broken(Map<Long,Double> d){Set<Long> s=new HashSet<>();for(var e:d.entrySet())if(e.getValue()>=10*tough(e.getKey()))s.add(e.getKey());return s;}
 static Set<Long> inRoom(Set<Long> s){Set<Long> o=new HashSet<>();for(long p:s){var b=BlockPos.of(p);if(b.getX()>=6&&b.getX()<=16&&b.getY()>=60)o.add(p);}return o;}
 static long median(long[] v){long[] c=v.clone();Arrays.sort(c);return c[c.length/2];}
 public static void main(String[] a){
  world();
  Object[][] cases={{"surface he18",new Vec3(0.5,60.5,0.5),18.0},{"in room he18",new Vec3(11.5,61.5,0.5),18.0},{"buried he18",new Vec3(0.5,45.5,0.5),18.0},
                    {"surface he30",new Vec3(0.5,60.5,0.5),30.0},{"in room he30",new Vec3(11.5,61.5,0.5),30.0}};
  for(int warm=0;warm<3;warm++)for(var cs:cases){var p=WarheadDestructionProfile.he((Double)cs[2]);long[] n=new long[1];production((Vec3)cs[1],p,7,n);dense((Vec3)cs[1],p,7,n);radial((Vec3)cs[1],p,7,n);}
  for(int pass=0;pass<2;pass++){if(pass==1){SNAP=new Snap();System.out.println("--- block reads from a section-style snapshot (palette lookup) ---");}
  for(int warm=0;warm<2;warm++)for(var cs:cases){var p=WarheadDestructionProfile.he((Double)cs[2]);long[] n=new long[1];dense((Vec3)cs[1],p,7,n);radial((Vec3)cs[1],p,7,n);if(SNAP!=null)dense3((Vec3)cs[1],p,7,n);}
  for(var cs:cases){
   String name=(String)cs[0];Vec3 o=(Vec3)cs[1];var p=WarheadDestructionProfile.he((Double)cs[2]);
   long[] tr=new long[5],ta=new long[5],tb=new long[5];Map<Long,Double> R=null,A=null,B=null;long[] n=new long[1];
   for(int k=0;k<5;k++){R=production(o,p,7,n);tr[k]=n[0];A=dense(o,p,7,n);ta[k]=n[0];B=radial(o,p,7,n);tb[k]=n[0];}
   int diff=0;double maxd=0;Set<Long> keys=new HashSet<>(R.keySet());keys.addAll(A.keySet());
   for(long kk:keys){double x=R.getOrDefault(kk,0.0),y=A.getOrDefault(kk,0.0);if(x!=y){diff++;maxd=Math.max(maxd,Math.abs(x-y));}}
   var br=broken(R);var bb=broken(B);Set<Long> inter=new HashSet<>(br);inter.retainAll(bb);Set<Long> uni=new HashSet<>(br);uni.addAll(bb);
   if(diff!=0)throw new AssertionError(name+": dense ray model differs from production in "+diff+" cells");
   System.out.printf(Locale.ROOT,"%-13s rays=%d r=%.1f | R %.2f ms | A %.2f ms (x%.0f) dose cells differ=%d max|d|=%.3g | B %.2f ms (x%.0f) broken R=%d B=%d overlap=%.0f%% room R=%d B=%d%n",
    name,p.rays(),p.radius(),median(tr)/1e6,median(ta)/1e6,(double)median(tr)/median(ta),diff,maxd,median(tb)/1e6,(double)median(tr)/median(tb),br.size(),bb.size(),100.0*inter.size()/Math.max(1,uni.size()),inRoom(br).size(),inRoom(bb).size());
   if(SNAP!=null){long[] t3=new long[7];Map<Long,Double> A3=null;for(int k=0;k<7;k++){A3=dense3(o,p,7,n);t3[k]=n[0];}
    int d3=0;Set<Long> k3=new HashSet<>(R.keySet());k3.addAll(A3.keySet());for(long kk:k3)if(!R.getOrDefault(kk,0.0).equals(A3.getOrDefault(kk,0.0)))d3++;
    if(d3!=0)throw new AssertionError(name+": dense ray model with reused buffers differs from production in "+d3+" cells");
    System.out.printf(Locale.ROOT,"%-13s   A3 reused buffers: %.2f ms (x%.0f vs R) dose cells differ=%d%n",name,median(t3)/1e6,(double)median(tr)/median(t3),d3);}
  }}
 }
}'''

if __name__=='__main__':
    with tempfile.TemporaryDirectory(prefix='destruction-proto-') as tmp:
        out=Path(tmp)
        files=dict(c.STUBS);files.update(FIXTURES)
        for name in c.ACTUAL+['DamageCellRef']:
            files[(c.PKG/(name+'.java')).as_posix()]=(c.ROOT/'src/main/java'/c.PKG/(name+'.java')).read_text(encoding='utf-8')
        files[(c.PKG/'Proto.java').as_posix()]=H
        for n,s in files.items():
            q=out/'src'/n;q.parent.mkdir(parents=True,exist_ok=True);q.write_text(s,encoding='utf-8')
        r=subprocess.run([c.tool('javac'),'-encoding','UTF-8','-d',str(out/'cls'),*map(str,(out/'src').rglob('*.java'))],capture_output=True,text=True)
        assert r.returncode==0,r.stderr[-3000:]
        r=subprocess.run([c.tool('java'),'-Dradaraddon.blastModel=rays','-Xms4g','-Xmx4g','-XX:+UseParallelGC','-cp',str(out/'cls'),'com.yourname.radaraddon.destruction.Proto'],capture_output=True,text=True,encoding='utf-8',errors='replace')
        print(r.stdout,end='')
        assert r.returncode==0,r.stderr[-2000:]
        print('PASS dense ray model identical to production in every case')

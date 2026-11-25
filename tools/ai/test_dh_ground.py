#!/usr/bin/env python3
"""PL-024 B: the parts of the rough-ground code that hold no game types, run as they are (javac + a probe).

DhGroundLane (which tiles, in what order), DhGroundMotion (speed by the clock), DhGroundBudget (what a client may
cost the server), DhGroundTile (keys, how far down a cell is drawn). With mutations: each must be noticed.
"""
import argparse
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DIR = ROOT / "src/main/java/com/yourname/radaraddon/dhground"
NAMES = ["DhGroundLane", "DhGroundMotion", "DhGroundBudget", "DhGroundTile", "DhGroundQuiet", "DhGroundRate", "DhGroundGroupRule", "DhGroundMerge", "DhGroundAsker", "DhGroundQueue", "DhGroundRings", "DhGroundMeshMath", "DhGroundColours", "DhGroundCover", "DhGroundAhead", "DhGroundTruthCache", "DhGroundDiskCache", "DhGroundSurfaceRule", "DhGroundTruthApply", "DhGroundTruthDisk", "DhGroundSplit", "DhGroundFine"]
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


PROBE = r"""package com.yourname.radaraddon.dhground;
import java.util.*;
public class Probe {
 // COVERFAST: the client as it is (asks a few a step, answers late and dropped when no longer wanted, a tier's buffer from a snapshot
 // going up some steps later), flying fast; returns how often a place about the camera had no live tile of any tier
 static int cornerF(int x,int z,boolean flat){ if(flat) return 70; return 64+(int)Math.floor(20*Math.sin(x*0.013)+15*Math.cos(z*0.021)+8*Math.sin((x+z)*0.05)+3*Math.sin(x*0.31)*Math.cos(z*0.27)); }
 static DhGroundTile cornerTile(int t,int tx,int tz,boolean flat){ int n=DhGroundTile.N, size=DhGroundTile.size(t), cell=DhGroundTile.cell(t);
  short[] h=new short[DhGroundTile.LATTICE*DhGroundTile.LATTICE]; for(int i=-1;i<=n;i++) for(int j=-1;j<=n;j++) h[DhGroundTile.at(i,j)]=(short)cornerF(DhGroundTile.middle(t,tx,i),DhGroundTile.middle(t,tz,j),flat);
  short[] c=new short[DhGroundTile.CORNERS*DhGroundTile.CORNERS]; for(int i=-1;i<=n+1;i++) for(int j=-1;j<=n+1;j++) c[(i+1)*DhGroundTile.CORNERS+j+1]=(short)cornerF(tx*size+i*cell,tz*size+j*cell,flat);
  return new DhGroundTile(t,tx,tz,(short)63,(short)-64,h,new short[n*n],null,null,null,c); }
 // TRUTH (FM2-1b): the surface rule on columns of runs; true columns laid into every tile that has them as a sample, the shared
 // edges still the same bits, a worse source not over a better one
 static void truthTest(){
  int A=DhGroundSurfaceRule.AIR, Lq=DhGroundSurfaceRule.LIQUID, Lv=DhGroundSurfaceRule.LEAVES, Lg=DhGroundSurfaceRule.LOG, Sn=DhGroundSurfaceRule.SNOW, So=DhGroundSurfaceRule.SOLID;
  int[] grass=DhGroundSurfaceRule.surface(new int[]{71,-64}, new int[]{319,70}, new int[]{A,So}, 2);
  int[] tree=DhGroundSurfaceRule.surface(new int[]{80,75,71,-64}, new int[]{319,79,74,70}, new int[]{A,Lv,Lg,So}, 4);
  int[] snow=DhGroundSurfaceRule.surface(new int[]{72,71,-64}, new int[]{319,71,70}, new int[]{A,Sn,So}, 3);
  int[] lake=DhGroundSurfaceRule.surface(new int[]{64,58,-64}, new int[]{319,63,57}, new int[]{A,Lq,So}, 3);
  int[] bridge=DhGroundSurfaceRule.surface(new int[]{81,80,64,50,-64}, new int[]{319,80,79,63,49}, new int[]{A,So,A,Lq,So}, 5);
  int[] isle=DhGroundSurfaceRule.surface(new int[]{161,159,71,-64}, new int[]{319,160,158,70}, new int[]{A,So,A,So}, 4);
  int[] snowLeaves=DhGroundSurfaceRule.surface(new int[]{159,158,156,148,-64}, new int[]{319,158,157,155,147}, new int[]{A,Sn,Lv,A,So}, 5);
  int[] cave=DhGroundSurfaceRule.surface(new int[]{71,61,41,-64}, new int[]{319,70,60,40}, new int[]{A,So,A,So}, 4);
  int[] ledge=DhGroundSurfaceRule.surface(new int[]{86,84,77,-64}, new int[]{319,85,83,76}, new int[]{A,So,A,So}, 4);
  String rule=grass[0]+","+tree[0]+"/"+tree[2]+","+snow[0]+"/"+snow[2]+","+lake[0]+"/"+lake[1]+"/"+lake[2]+","+bridge[0]+"/"+bridge[1]+"/"+bridge[2]+","+isle[0]+"/"+isle[2]+","+ledge[0]+"/"+ledge[2]+","+cave[0]+"/"+cave[2]+","+snowLeaves[0]+"/"+snowLeaves[2];
  Random r=new Random(11); Map<Long,DhGroundTile> had=new HashMap<>();
  for(int t=0;t<=3;t++) for(int a=-3;a<=3;a++) for(int b=-3;b<=3;b++){ DhGroundTile x=cornerTile(t,a,b,false); had.put(x.key(),x); }
  List<DhGroundTruthApply.Column> cols=new ArrayList<>(); Map<Long,Integer> want=new HashMap<>();
  for(int q=0;q<3000;q++){ int t=r.nextInt(4), cell=DhGroundTile.cell(t); int x=(r.nextInt(40)-20)*cell+(q%2==0?0:cell/2), z=(r.nextInt(40)-20)*cell+(q%2==0?0:cell/2);
   long ck=(long)x<<32|(z&0xFFFFFFFFL); if(want.containsKey(ck)) continue; int g=40+r.nextInt(60); want.put(ck,g); cols.add(new DhGroundTruthApply.Column(x,z,g,q%7==0?63:DhGroundSurfaceRule.NO_WATER,DhGroundTruthApply.L0)); }
  Map<Long,DhGroundTile> out=DhGroundTruthApply.apply(cols, had::get, 3); had.putAll(out);
  int notLaid=0, edgeAfter=0, laid=0;
  for(DhGroundTile x:had.values()){ int n=DhGroundTile.N, size=x.size(), cell=x.cell();
   for(int i=-1;i<=n+1;i++) for(int j=-1;j<=n+1;j++){ long ck=(long)(x.tx*size+i*cell)<<32|((x.tz*size+j*cell)&0xFFFFFFFFL); Integer g=want.get(ck); if(g==null) continue; laid++; if(x.corner(i,j)!=g) notLaid++; }
   for(int i=-1;i<=n;i++) for(int j=-1;j<=n;j++){ long ck=(long)(DhGroundTile.middle(x.tier,x.tx,i))<<32|(DhGroundTile.middle(x.tier,x.tz,j)&0xFFFFFFFFL); Integer g=want.get(ck); if(g==null) continue; laid++; if(x.height(i,j)!=g) notLaid++; }
   DhGroundTile nb=had.get(DhGroundTile.key(x.tier,x.tx+1,x.tz)); if(nb!=null) for(int w=0;w<=40;w++){ double v=w*DhGroundTile.N/40.0; if(Double.doubleToLongBits(DhGroundMeshMath.surfaceAt(x,DhGroundTile.N,v))!=Double.doubleToLongBits(DhGroundMeshMath.surfaceAt(nb,0,v))) edgeAfter++; } }
  List<DhGroundTruthApply.Column> worse=new ArrayList<>(); for(DhGroundTruthApply.Column c:cols) worse.add(new DhGroundTruthApply.Column(c.x(),c.z(),c.ground()+5,c.water(),DhGroundTruthApply.L1));
  Map<Long,DhGroundTile> out2=DhGroundTruthApply.apply(worse, had::get, 3);
  System.out.println("TRUTH rule="+rule+" laid="+(laid>1000)+" notLaid="+notLaid+" edgeAfter="+edgeAfter+" changed="+(out.size()>50)+" worse="+out2.size());
 }
 // TRUTHDISK (FM2-1b): true columns on disk: not had until their region is loaded (off the caller's thread); back the same
 // after a close and reopen (water none kept as none, negative places, tier 0's middles); off the lattice not kept; another
 // stamp not read and the file gone; no .tmp left
 static void truthDiskTest(){
  try{
   java.nio.file.Path dir=java.nio.file.Files.createTempDirectory("truthdisk");
   DhGroundTruthDisk d=new DhGroundTruthDisk(dir,7L,1L<<30,x->{});
   boolean first=d.get(8,16)==null, early=d.put(8,16,70,62,1); d.get(-8,-16); d.get(-4,-516);
   d.settle();
   d.put(8,16,70,62,1); d.put(12,20,50,DhGroundSurfaceRule.NO_WATER,4); d.put(-8,-16,33,DhGroundSurfaceRule.NO_WATER,0); d.put(-4,-516,-40,-41,2); d.put(9,16,99,99,0);
   boolean off=DhGroundTruthDisk.slot(9,16)==-1 && d.get(9,16)==null;
   d.close();
   DhGroundTruthDisk e=new DhGroundTruthDisk(dir,7L,1L<<30,x->{});
   boolean lazy=e.get(8,16)==null; e.get(-8,-16); e.get(-4,-516); e.settle();
   StringBuilder back=new StringBuilder();
   for(int[] at:new int[][]{{8,16},{12,20},{-8,-16},{-4,-516}}){ int[] c=e.get(at[0],at[1]); back.append(back.length()==0?"":",").append(c==null?"null":c[0]+"/"+(c[1]==DhGroundSurfaceRule.NO_WATER?"none":""+c[1])+"/"+c[2]); }
   e.close();
   DhGroundTruthDisk o=new DhGroundTruthDisk(dir,8L,1L<<30,x->{});
   o.get(8,16); o.settle();
   boolean other=o.get(8,16)==null && !java.nio.file.Files.exists(dir.resolve(DhGroundTruthDisk.name(8,16)));
   o.close();
   long tmp; try(var st=java.nio.file.Files.list(dir)){ tmp=st.filter(q->q.toString().endsWith(".tmp")).count(); }
   System.out.println("TRUTHDISK first="+first+" early="+early+" back="+back+" off="+off+" lazy="+lazy+" other="+other+" tmp="+tmp);
  } catch(Exception ex){ System.out.println("TRUTHDISK error="+ex); }
 }
 // SPLIT (FM2-1b adaptive cells): every template covers its cell once (twice-area 32 in quarter units, all counter-clockwise,
 // no vertex inside another's edge); 1e5 random shared cell edges carry the same vertices from both sides (no T-vertex)
 static int hSplit(int x, int z){ int k=x*73856093^z*19349663; k^=k>>>13; return 64+(int)Math.round(18*Math.sin(x/37.0)+12*Math.cos(z/23.0)+6*Math.sin((x+z)/9.0))+Math.floorMod(k,3)-1; }
 static boolean fanAt(int x0,int z0,int c){ double a=hSplit(x0,z0),b=hSplit(x0+c,z0),d=hSplit(x0,z0+c),e=hSplit(x0+c,z0+c),m=hSplit(x0+c/2,z0+c/2); return Math.abs(m-(a+b+d+e)/4)>DhGroundMeshMath.FAN_EPS*c/8.0; }
 static java.util.Set<Long> edgeVerts(int gx,int gz,int side,java.util.Map<Long,Boolean> fl){
  final int C=8,q=C/4; java.util.function.BiFunction<Integer,Integer,Boolean> f=(a,b)->fl.computeIfAbsent((long)a<<32|(b&0xFFFFFFFFL),k->DhGroundSplit.split(Probe::hSplit,a,b,C,2.0,true,63));
  boolean self=f.apply(gx,gz); int mask=DhGroundSplit.mask(self,f.apply(gx,gz-1),f.apply(gx+1,gz),f.apply(gx,gz+1),f.apply(gx-1,gz));
  int sub=0; for(int k=0;k<4;k++) if(fanAt(gx*C+(k&1)*4,gz*C+(k>>1)*4,4)) sub|=1<<k;
  int[] t=DhGroundSplit.triangles(self,mask,fanAt(gx*C,gz*C,C),sub); java.util.Set<Long> out=new java.util.TreeSet<>();
  for(int i=0;i<t.length;i+=2){ int u=t[i],v=t[i+1]; boolean on= side==0? v==0 : side==1? u==4 : side==2? v==4 : u==0; if(on) out.add((long)(gx*C+u*q)<<32|((gz*C+v*q)&0xFFFFFFFFL)); }
  return out; }
 static void splitTest(){
  int bad=0, neg=0, inner=0, n=0;
  for(int split=0;split<2;split++) for(int mask=0;mask<16;mask++) for(int fan=0;fan<2;fan++) for(int sub=0;sub<16;sub++){
   if(split==1&&mask!=15) continue; if(split==0&&sub!=0) continue; if(mask!=0&&fan!=0) continue;
   int[] t=DhGroundSplit.triangles(split==1,mask,fan==1,sub); long area=0; n++;
   java.util.Set<Long> vs=new java.util.HashSet<>(); for(int i=0;i<t.length;i+=2) vs.add((long)t[i]<<32|t[i+1]);
   for(int i=0;i<t.length;i+=6){ long cr=(long)(t[i+2]-t[i])*(t[i+5]-t[i+1])-(long)(t[i+4]-t[i])*(t[i+3]-t[i+1]); if(cr<=0) neg++; area+=cr;
    for(int e=0;e<3;e++){ int ax=t[i+2*e],ay=t[i+2*e+1],bx=t[i+(2*e+2)%6],by=t[i+(2*e+3)%6];
     for(long v:vs){ int px=(int)(v>>32),py=(int)v; if((px==ax&&py==ay)||(px==bx&&py==by)) continue; long c2=(long)(bx-ax)*(py-ay)-(long)(by-ay)*(px-ax); if(c2!=0) continue; if(Math.min(ax,bx)<=px&&px<=Math.max(ax,bx)&&Math.min(ay,by)<=py&&py<=Math.max(ay,by)) inner++; } } }
   if(area!=32) bad++; }
  java.util.Map<Long,Boolean> fl=new java.util.HashMap<>(); Random r=new Random(17); int differ=0, withMid=0;
  for(int k=0;k<100000;k++){ int gx=r.nextInt(4000)-2000, gz=r.nextInt(4000)-2000; boolean east=r.nextBoolean();
   java.util.Set<Long> a=edgeVerts(gx,gz,east?1:2,fl), b=east? edgeVerts(gx+1,gz,3,fl) : edgeVerts(gx,gz+1,0,fl);
   if(!a.equals(b)) differ++; if(a.size()>2) withMid++; }
  // a tile's border drawn from its ring flags (the neighbour not yet had) against the same border once the neighbour's own
  // flags are had: for every border cell of 300 random tile pairs, the edge mask from the ring and from the neighbour the same
  int ringDiffer=0, n8=DhGroundTile.N;
  for(int k=0;k<300;k++){ int tx=r.nextInt(400)-200, tz=r.nextInt(400)-200;
   boolean[] A=DhGroundSplit.flags(Probe::hSplit,tx,tz,n8,8,2.0,true,63), B=DhGroundSplit.flags(Probe::hSplit,tx+1,tz,n8,8,2.0,true,63), Cn=DhGroundSplit.flags(Probe::hSplit,tx,tz+1,n8,8,2.0,true,63);
   for(int j=-1;j<=n8;j++){ if(DhGroundSplit.flag(A,n8,n8,j)!=DhGroundSplit.flag(B,n8,0,j)) ringDiffer++; if(DhGroundSplit.flag(A,n8,n8-1,j)!=DhGroundSplit.flag(B,n8,-1,j)) ringDiffer++; }
   for(int i=-1;i<=n8;i++){ if(DhGroundSplit.flag(A,n8,i,n8)!=DhGroundSplit.flag(Cn,n8,i,0)) ringDiffer++; if(DhGroundSplit.flag(A,n8,i,n8-1)!=DhGroundSplit.flag(Cn,n8,i,-1)) ringDiffer++; }
   for(int j=0;j<n8;j++){ int fromRing=DhGroundSplit.mask(DhGroundSplit.flag(A,n8,n8-1,j),DhGroundSplit.flag(A,n8,n8-1,j-1),DhGroundSplit.flag(A,n8,n8,j),DhGroundSplit.flag(A,n8,n8-1,j+1),DhGroundSplit.flag(A,n8,n8-2,j));
    int fromNb=DhGroundSplit.mask(DhGroundSplit.flag(A,n8,n8-1,j),DhGroundSplit.flag(A,n8,n8-1,j-1),DhGroundSplit.flag(B,n8,0,j),DhGroundSplit.flag(A,n8,n8-1,j+1),DhGroundSplit.flag(A,n8,n8-2,j));
    if(fromRing!=fromNb) ringDiffer++; } }
  long splitN=fl.values().stream().filter(x->x).count();
  System.out.println("SPLIT templates="+n+" badArea="+bad+" neg="+neg+" inner="+inner+" edges=100000 differ="+differ+" midShare="+(withMid>5000&&withMid<95000)+" splitShare="+(100*splitN/fl.size())+" ringDiffer="+ringDiffer+" selfMask="+DhGroundSplit.mask(true,false,false,false,false));
 }
 // FINE (FM2-1b adaptive cells' tile data): made from the column heights, the flags DhGroundSplit's; written and read back the
 // same (big differences escaped); two neighbouring tiles agree on their shared edge's middles (had or not, and the value);
 // the adaptive level down at once, up after CALM seconds
 static DhGroundTile fineTile(int tx,int tz){ return fineTile(tx,tz,false); }
 static DhGroundTile fineTile(int tx,int tz,boolean edges){ int n=DhGroundTile.N, size=DhGroundTile.size(0), cell=DhGroundTile.cell(0);
  short[] h=new short[DhGroundTile.LATTICE*DhGroundTile.LATTICE]; for(int i=-1;i<=n;i++) for(int j=-1;j<=n;j++) h[DhGroundTile.at(i,j)]=(short)hSplit(DhGroundTile.middle(0,tx,i),DhGroundTile.middle(0,tz,j));
  short[] c=new short[DhGroundTile.CORNERS*DhGroundTile.CORNERS]; for(int i=-1;i<=n+1;i++) for(int j=-1;j<=n+1;j++) c[(i+1)*DhGroundTile.CORNERS+j+1]=(short)hSplit(tx*size+i*cell,tz*size+j*cell);
  DhGroundTile t=new DhGroundTile(0,tx,tz,(short)63,(short)-64,h,new short[n*n],null,null,null,c); return t.withFine(edges? DhGroundFine.make(Probe::hSplit,t,1.0,true,true) : DhGroundFine.make(Probe::hSplit,t,2.0,true)); }
 // Exact, independent cases rather than depending on random tiles containing
 // a suitable split. Use both signs around the reserved -128 escape code.
 static boolean fineExact(){
  int n=DhGroundFine.N, f=DhGroundFine.F;
  boolean[] neighbour=new boolean[f*f];
  neighbour[f]=true; // cell (0,-1), south of edgeX(0,0)
  neighbour[1]=true; // cell (-1,0), west of edgeZ(0,0)
  DhGroundFine borders=new DhGroundFine(neighbour,DhGroundFine.filled(n*(n+1)),DhGroundFine.filled((n+1)*n),DhGroundFine.filled(n*n*4));
  if(!borders.hasEdgeX(0,0)||!borders.hasEdgeZ(0,0)||borders.hasEdgeX(1,1)||borders.hasEdgeZ(1,1)) return false;
  boolean[] flags=new boolean[f*f]; flags[f+1]=true;
  short[] ex=DhGroundFine.filled(n*(n+1)), ez=DhGroundFine.filled((n+1)*n), sub=DhGroundFine.filled(n*n*4);
  DhGroundTile t=cornerTile(0,0,0,true);
  ex[DhGroundFine.edgeXAt(0,0)]=(short)(DhGroundFine.guessEdgeX(t,0,0)-129);
  ex[DhGroundFine.edgeXAt(0,1)]=(short)(DhGroundFine.guessEdgeX(t,0,1)+129);
  ez[DhGroundFine.edgeZAt(0,0)]=(short)DhGroundFine.guessEdgeZ(t,0,0);
  // The other required edge is deliberately NONE.
  int[] deltas={-128,-127,127,128};
  for(int k=0;k<4;k++) sub[DhGroundFine.subAt(0,0,k)]=(short)(DhGroundFine.guessSub(t,0,0,k)+deltas[k]);
  t=t.withFine(new DhGroundFine(flags,ex,ez,sub));
  try{
   java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream();
   DhGroundFine.write(new java.io.DataOutputStream(bytes),t);
   // 4 edge samples + 4 sub samples: escaped 5 times, one-byte 3 times.
   if(bytes.size()!=(f*f+7)/8+18) return false;
   java.io.ByteArrayInputStream input=new java.io.ByteArrayInputStream(bytes.toByteArray());
   DhGroundFine back=DhGroundFine.read(new java.io.DataInputStream(input),t);
   return input.available()==0 && Arrays.equals(back.split,flags) && Arrays.equals(back.edgeX,ex)
     && Arrays.equals(back.edgeZ,ez) && Arrays.equals(back.sub,sub);
  }catch(Exception e){return false;}
 }
 static void fineTest(){
  int n=DhGroundTile.N, bad=0, edgeBad=0, flagBad=0, had=0; Random r=new Random(23); long bytes=0;
  for(int q=0;q<200;q++){ int tx=r.nextInt(300)-150, tz=r.nextInt(300)-150; DhGroundTile t=fineTile(tx,tz), e=fineTile(tx+1,tz);
   // (a sample far off its guess, escaped)
   if(q==0) for(int k=0;k<t.fine.sub.length;k++) if(t.fine.sub[k]!=DhGroundTile.NONE){ t.fine.sub[k]=(short)(t.fine.sub[k]+300); break; }
   try{ java.io.ByteArrayOutputStream bo=new java.io.ByteArrayOutputStream(); DhGroundFine.write(new java.io.DataOutputStream(bo),t); bytes+=bo.size();
    DhGroundFine back=DhGroundFine.read(new java.io.DataInputStream(new java.io.ByteArrayInputStream(bo.toByteArray())),t);
    if(!java.util.Arrays.equals(back.split,t.fine.split)||!java.util.Arrays.equals(back.edgeX,t.fine.edgeX)||!java.util.Arrays.equals(back.edgeZ,t.fine.edgeZ)||!java.util.Arrays.equals(back.sub,t.fine.sub)) bad++;
   } catch(Exception ex){ bad++; }
   boolean[] fl=DhGroundSplit.flags(Probe::hSplit,tx,tz,n,8,2.0,true,63); if(!java.util.Arrays.equals(fl,t.fine.split)) flagBad++;
   for(int j=0;j<n;j++){ boolean a=t.fine.hasEdgeZ(n,j), b=e.fine.hasEdgeZ(0,j); if(a!=b) edgeBad++; if(a&&b){ had++; if(t.fine.edgeZ[DhGroundFine.edgeZAt(n,j)]!=e.fine.edgeZ[DhGroundFine.edgeZAt(0,j)]) edgeBad++; } } }
  // the server's edge rule: flags as flagsByEdges, two tiles side by side agree on their shared edge, some cells split, not all
  int edgeRuleBad=0, edgeSplit=0, edgeCells=0, needMissing=0;
  for(int q=0;q<200;q++){ int tx=r.nextInt(300)-150, tz=r.nextInt(300)-150; DhGroundTile t=fineTile(tx,tz,true), e=fineTile(tx,tz+1,true);
   if(!java.util.Arrays.equals(t.fine.split,DhGroundSplit.flagsByEdges(Probe::hSplit,tx,tz,n,8,1.0,63))) edgeRuleBad++;
   for(int i=0;i<n;i++){ boolean a=t.fine.hasEdgeX(i,n), b=e.fine.hasEdgeX(i,0); if(a!=b) edgeRuleBad++; if(a&&b&&t.fine.edgeX[DhGroundFine.edgeXAt(i,n)]!=e.fine.edgeX[DhGroundFine.edgeXAt(i,0)]) edgeRuleBad++; }
   edgeSplit+=t.fine.splitCells(); edgeCells+=n*n;
   // every edge middle a cell's triangles need (its mask) is had: S edgeX(i,j), N edgeX(i,j+1), W edgeZ(i,j), E edgeZ(i+1,j)
   for(int i=0;i<n;i++) for(int j=0;j<n;j++){ DhGroundFine f=t.fine; int mk=DhGroundSplit.mask(f.split(i,j),f.split(i,j-1),f.split(i+1,j),f.split(i,j+1),f.split(i-1,j));
    if((mk&DhGroundSplit.S)!=0&&!f.hasEdgeX(i,j)) needMissing++; if((mk&DhGroundSplit.N)!=0&&!f.hasEdgeX(i,j+1)) needMissing++; if((mk&DhGroundSplit.W)!=0&&!f.hasEdgeZ(i,j)) needMissing++; if((mk&DhGroundSplit.E)!=0&&!f.hasEdgeZ(i+1,j)) needMissing++; } }
  // the answers kept across tiles: the same flags as without (tiles in a row, so rings come from the cache)
  java.util.Map<Long,Boolean> cache=new java.util.HashMap<>(); int cacheBad=0;
  for(int tx=-6;tx<6;tx++) for(int tz=-6;tz<6;tz++) if(!java.util.Arrays.equals(DhGroundSplit.flagsByEdges(Probe::hSplit,tx,tz,n,8,1.0,63,cache),DhGroundSplit.flagsByEdges(Probe::hSplit,tx,tz,n,8,1.0,63))) cacheBad++;
  // a shore inside a cell (a sub-cell's middle across the sea, the nine points on one side, near it): split
  java.util.function.IntBinaryOperator lake=(x,z)-> (x==2&&z==2)? 62 : 64;
  boolean inside=DhGroundSplit.splitByEdges(lake,0,0,8,1.0,63);
  // A shore at ONE corner: no edge deviation above 1 and no wet quarter
  // center. Only the explicit corner/edge water transition rule can split.
  java.util.function.IntBinaryOperator cornerShore=(x,z)->x==0&&z==0?62: x==4&&z==0||x==0&&z==4?63:64;
  boolean cornerWet=DhGroundSplit.splitByEdges(cornerShore,0,0,8,1.0,63);
  // Independent world-coordinate oracle for BOTH cached and uncached rings.
  // Flat 70 except a single raised edge midpoint in world cell (0,-1).
  // Both tiles containing that world cell must agree with splitByEdges itself.
  java.util.function.IntBinaryOperator ringHeight=(x,z)->x==4&&z==-8?90:70;
  boolean[] ringRaw=DhGroundSplit.flagsByEdges(ringHeight,0,0,n,8,1.0,63);
  java.util.Map<Long,Boolean> ringCache=new java.util.HashMap<>();
  boolean[] ringCached=DhGroundSplit.flagsByEdges(ringHeight,0,0,n,8,1.0,63,ringCache);
  boolean ringOracle=DhGroundSplit.splitByEdges(ringHeight,0,-1,8,1.0,63)
    && !DhGroundSplit.splitByEdges(ringHeight,0,0,8,1.0,63);
  for(int i=-1;i<=n;i++) for(int j=-1;j<=n;j++){
   boolean expected=DhGroundSplit.splitByEdges(ringHeight,i,j,8,1.0,63);
   ringOracle &= DhGroundSplit.flag(ringRaw,n,i,j)==expected && DhGroundSplit.flag(ringCached,n,i,j)==expected;
  }
  // the level: busy 90% -> 0 at once; calm 9 s still 0, the 10th 2; 70% -> 1
  int[] lv={2,0}; lv=DhGroundSplit.nextLevel(lv[0],lv[1],0.9,20); int down=lv[0]; for(int s2=0;s2<9;s2++) lv=DhGroundSplit.nextLevel(lv[0],lv[1],0.3,20); int at9=lv[0]; lv=DhGroundSplit.nextLevel(lv[0],lv[1],0.3,20); int at10=lv[0];
  int mid=DhGroundSplit.nextLevel(2,0,0.7,20)[0], tick=DhGroundSplit.nextLevel(2,0,0.3,50)[0];
  System.out.println("FINE roundTrip="+bad+" flags="+flagBad+" edge="+edgeBad+" shared="+(had>50)+" bytes="+(bytes/200)+" level="+down+","+at9+","+at10+","+mid+","+tick+" edgeRule="+edgeRuleBad+" edgeSome="+(edgeSplit>edgeCells/10&&edgeSplit<edgeCells*9/10)+" cache="+cacheBad+" insideShore="+inside+" needMissing="+needMissing+" cornerWet="+cornerWet+" ringOracle="+ringOracle+" exact="+fineExact());
 }
 static int run(int seed, int CS, int ASKS){
   Random rnd=new Random(seed); int top=5; double[] rad=DhGroundRings.radii(top+1,0,48);
   Set<Long> have=new HashSet<>(), drawn=new HashSet<>(); List<Set<Long>> live=new ArrayList<>(); for(int t=0;t<=top;t++) live.add(new HashSet<>());
   @SuppressWarnings("unchecked") Set<Long>[] flightKeys=new Set[top+1]; int[] flightLeft=new int[top+1]; boolean[] dirty=new boolean[top+1];
   Map<Long,Integer> asked=new HashMap<>(); // key -> arrival step
   Set<Long> wanted=new HashSet<>(), split=new HashSet<>();
   double cx=0,cz=0; int bare=0, looked=0; String first=null;
   for(int step=0;step<800;step++){
     if(step>=300 && step<700){ cx+=CS; cz+=CS/5; }
     long[] keys=DhGroundRings.tiers(cx,cz,rad); wanted=new HashSet<>(); for(long k:keys) wanted.add(k);
     split=new HashSet<>(); for(long k:keys) for(long p=DhGroundTile.parent(k); p!=DhGroundTile.NONE_KEY && DhGroundTile.keyTier(p)<=top && split.add(p); p=DhGroundTile.parent(p)){}
     final Set<Long> wf=wanted, sf=split, df=drawn; have.removeIf(k->!wf.contains(k)&&!sf.contains(k)&&!df.contains(k));
     // asks: up to 6 a step, nearest first; arrive 2..12 steps later; dropped if not wanted then
     final Map<Long,Integer> af=asked; final Set<Long> hf=have;
     long[] ord=step>=300? DhGroundCover.byWay(keys,cx,cz,CS,CS/5,20) : keys; long[] nx=true? DhGroundCover.askOrder(ord,wanted,split,hf::contains,k->af.containsKey(k),top,step<300?400:ASKS) : null;
     if(nx==null){ int n=0; for(long k:keys){ if(n>=(step<300?400:ASKS)) break; if(have.contains(k)||asked.containsKey(k)) continue; asked.put(k, step+2+rnd.nextInt(step<300?3:11)); n++; } }
     else for(long k:nx) asked.put(k, step+2+rnd.nextInt(step<300?3:11));
     for(Iterator<Map.Entry<Long,Integer>> it=asked.entrySet().iterator(); it.hasNext();){ Map.Entry<Long,Integer> e=it.next(); if(e.getValue()<=step){ it.remove(); if(wanted.contains(e.getKey())||split.contains(e.getKey())) have.add(e.getKey()); } }
     asked.keySet().removeIf(k->!wf.contains(k)&&!sf.contains(k));
     java.util.function.LongPredicate lp=k->live.get(DhGroundTile.keyTier(k)).contains(k);
     Set<Long> nd=DhGroundCover.drawn(wanted,split,have::contains,drawn,lp,top);
     for(long k:nd) if(!drawn.contains(k)) dirty[DhGroundTile.keyTier(k)]=true; for(long k:drawn) if(!nd.contains(k)) dirty[DhGroundTile.keyTier(k)]=true; drawn=nd;
     // builds: a tier dirty and not building takes a snapshot now; it goes live 1..4 steps later (one swap a step at most)
     boolean swapped=false;
     for(int t=0;t<=top;t++){
       if(flightKeys[t]!=null){ if(--flightLeft[t]<=0 && !swapped){ live.set(t,flightKeys[t]); flightKeys[t]=null; swapped=true;
         nd=DhGroundCover.drawn(wanted,split,have::contains,drawn,lp,top); for(long k:nd) if(!drawn.contains(k)) dirty[DhGroundTile.keyTier(k)]=true; for(long k:drawn) if(!nd.contains(k)) dirty[DhGroundTile.keyTier(k)]=true; drawn=nd; } }
       else if(dirty[t]){ dirty[t]=false; Set<Long> s=new HashSet<>(); for(long k:drawn) if(DhGroundTile.keyTier(k)==t && have.contains(k)) s.add(k); flightKeys[t]=s; flightLeft[t]=1+rnd.nextInt(4); }
     }
     // screen: places near the camera covered by a live tile at any tier
     double span=rad[top]*0.45;
     if(step>300) for(int pi=0;pi<400;pi++){ double px=cx-span+2*span*((pi%20)+0.5)/20, pz=cz-span+2*span*((pi/20)+0.5)/20; boolean on=false;
       for(int t=0;t<=top&&!on;t++){ double sz=DhGroundTile.size(t); if(live.get(t).contains(DhGroundTile.key(t,(int)Math.floor(px/sz),(int)Math.floor(pz/sz)))) on=true; }
       looked++; if(!on){ bare++; if(first==null){ StringBuilder b=new StringBuilder("step="+step+" p="+(int)px+","+(int)pz+" cam="+(int)cx+","+(int)cz);
         for(int t=0;t<=top;t++){ double sz=DhGroundTile.size(t); long k=DhGroundTile.key(t,(int)Math.floor(px/sz),(int)Math.floor(pz/sz)); b.append(" "+t+":"+(wanted.contains(k)?"W":"")+(split.contains(k)?"S":"")+(asked.containsKey(k)?"a":"")+(have.contains(k)?"H":"")+(drawn.contains(k)?"D":"")+(live.get(t).contains(k)?"L":"")+(flightKeys[t]!=null&&flightKeys[t].contains(k)?"F":"")); }
         first=b.toString(); } } }
   }
   return bare;
 }
 static boolean has(long[] a,int x,int z){ for(long k:a) if(k==DhGroundTile.key(x,z)) return true; return false; }
 static int at(long[] a,int x,int z){ for(int i=0;i<a.length;i++) if(a[i]==DhGroundTile.key(x,z)) return i; return -1; }
 public static void main(String[] a){
  DhGroundMeshMath.curved=true; // (meshCornerCurve on: the new corners checked; off, they are the mean, as before)
  if(a.length>0){
   switch(a[0]){
    case "TRUTH": truthTest(); return;
    case "TRUTHDISK": truthDiskTest(); return;
    case "SPLIT": splitTest(); return;
    case "FINE": fineTest(); return;
    case "COVERFAST": System.out.println("COVERFAST bare="+(run(1,70,6)+run(2,200,6))); return;
    default: throw new IllegalArgumentException("unknown focused probe "+a[0]);
   }
  }
  // LANE, straight along +x from the middle of tile (0,0): rows -1..2, one to either side
  long[] l=DhGroundLane.wanted(64,64,250,0,1,2);
  Set<Long> s=new HashSet<>(); for(long k:l) s.add(k);
  System.out.println("STRAIGHT n="+l.length+" distinct="+s.size()+" behind="+has(l,-1,0)+" far="+(has(l,2,-1)&&has(l,2,1))+" tooFar="+has(l,3,0)+" tooWide="+has(l,0,2)
   +" nearFirst="+(at(l,0,0)<at(l,2,0)&&at(l,-1,0)<at(l,0,0))+" middleFirst="+(at(l,1,0)<at(l,1,1)&&at(l,1,0)<at(l,1,-1)));
  // LANE, every way across the grid: no tile whose middle is well inside the lane is left out, none is named twice, none is far outside
  int holes=0, twice=0, outside=0, most=0;
  for(int deg=0;deg<360;deg+=7){ double ux=Math.cos(Math.toRadians(deg)), uz=Math.sin(Math.toRadians(deg)); int half=6, ahead=14; double x=-777.3, z=4321.9;
   long[] w=DhGroundLane.wanted(x,z,200*ux,200*uz,half,ahead); Set<Long> seen=new HashSet<>(); for(long k:w) if(!seen.add(k)) twice++; most=Math.max(most,w.length);
   for(long k:w){ double dx=(DhGroundTile.keyX(k)+0.5)*128-x, dz=(DhGroundTile.keyZ(k)+0.5)*128-z, al=(dx*ux+dz*uz)/128, si=(-dx*uz+dz*ux)/128; if(al<-1.6||al>ahead+0.6||Math.abs(si)>half+0.6) outside++; }
   int cx=(int)Math.floor(x/128), cz=(int)Math.floor(z/128);
   for(int i=-30;i<=30;i++) for(int j=-30;j<=30;j++){ double dx=(cx+i+0.5)*128-x, dz=(cz+j+0.5)*128-z, al=(dx*ux+dz*uz)/128, si=(-dx*uz+dz*ux)/128;
    if(al>=-1.4&&al<=ahead+0.4&&Math.abs(si)<=half+0.4&&!seen.contains(DhGroundTile.key(cx+i,cz+j))) holes++; } }
  System.out.println("ASKEW holes="+holes+" twice="+twice+" outside="+outside+" most="+most+" still="+DhGroundLane.wanted(0,0,0,0,6,14).length);
  // the order askew: what is nearer along the way comes first
  long[] d=DhGroundLane.wanted(64,64,100,100,2,6); int bad=0; double last=-9;
  for(long k:d){ double dx=(DhGroundTile.keyX(k)+0.5)*128-64, dz=(DhGroundTile.keyZ(k)+0.5)*128-64, al=(dx+dz)/Math.sqrt(2)/128; if(Math.floor(al+1.5)<last) bad++; last=Math.floor(al+1.5); }
  System.out.println("ORDER bad="+bad+" away="+DhGroundLane.away(DhGroundTile.key(10,-3),64,64)+" awayNeg="+DhGroundLane.away(DhGroundTile.key(-1,-1),-1,-1));
  // MOTION
  DhGroundMotion m=new DhGroundMotion(); long t=1_000_000_000L;
  for(int i=0;i<=20;i++) m.add(t+i*50_000_000L, i*12.5, 100-i*2.5);
  System.out.println(String.format(Locale.ROOT,"FLY vx=%.0f vz=%.0f speed=%.0f",m.vx,m.vz,m.speed()));
  // the camera's place is a frame's: the same for three ticks running, and older than the tick by a time that changes (0 or 80 ms)
  DhGroundMotion b=new DhGroundMotion(); long tb=5_000_000_000L; double xb=0; double worst=0;
  for(int i=0;i<90;i++){ tb+=50_000_000L; if(i%3==0){ long lag=(i%2==0)?0:80_000_000L; xb=250*(tb-lag-5_000_000_000L)/1e9; } b.add(tb,xb,0); if(i>30) worst=Math.max(worst,Math.abs(b.speed()-250)); }
  for(int i=0;i<30;i++){ tb+=50_000_000L; b.add(tb,xb,0); }
  System.out.println(String.format(Locale.ROOT,"BUNCHED worst=%.0f stopped=%.0f",worst,b.speed()));
  // a teleport: nothing of the speed before, and no speed made of the jump
  m.add(t+21*50_000_000L, 9000, 9000); double afterJump=m.speed();
  m.add(t+22*50_000_000L, 9000, 9000); double afterJump2=m.speed();
  for(int i=23;i<=40;i++) m.add(t+i*50_000_000L, 9000+(i-22)*5.0, 9000);
  System.out.println(String.format(Locale.ROOT,"TELEPORT after=%.0f after2=%.0f later=%.0f",afterJump,afterJump2,m.speed()));
  DhGroundMotion st=new DhGroundMotion(); for(int i=0;i<20;i++) st.add(t+i*50_000_000L, 5, 5);
  // a long pause (the game stood still): not one journey
  st.add(t+60_000_000_000L, 500, 5); System.out.println(String.format(Locale.ROOT,"STILL speed=%.0f",st.speed()));
  // BUDGET
  DhGroundBudget g=new DhGroundBudget(); int first=0; while(first<1000&&g.take(0,60)) first++;
  int half=0; while(half<1000&&g.take(500_000_000L,60)) half++;
  int idle=0; while(idle<1000&&g.take(3_600_000_000_000L,60)) idle++;
  int back=0; while(back<1000&&g.take(3_500_000_000_000L,60)) back++;
  System.out.println("BUDGET first="+first+" half="+half+" idle="+idle+" back="+back);
  // DH-B2-P0: one lane's worth to begin with; once spent, not filled beyond two seconds' worth again
  DhGroundBudget gl=new DhGroundBudget(); int lane=0; while(lane<1000&&gl.take(0,60,208)) lane++;
  int lidle=0; while(lidle<1000&&gl.take(3_600_000_000_000L,60,208)) lidle++;
  DhGroundBudget gs=new DhGroundBudget(); int small=0; while(small<1000&&gs.take(0,60,10)) small++;
  DhGroundBudget gp=new DhGroundBudget(); int part=0; for(int i=0;i<100;i++) if(gp.take(0,60,208)) part++; int partLater=0; while(partLater<1000&&gp.take(1_000_000_000L,60,208)) partLater++;
  System.out.println("LANEBUDGET lane="+lane+" idle="+lidle+" small="+small+" partLater="+partLater);
  // DH-B2-P0: QUIET. Asks with no answer for 10 s: silent 10 s. An answer within that: never silent. Answers without ground, 240 running: silent.
  long S=1_000_000_000L; DhGroundQuiet q=new DhGroundQuiet(); int silentAt=-1, backAt=-1;
  for(int i=0;i<=40;i++){ long now=100*S+i*S/2; boolean may=q.may(now); if(!may&&silentAt<0) silentAt=i; if(may&&silentAt>=0&&backAt<0) backAt=i; if(may) q.asked(now); }
  DhGroundQuiet q2=new DhGroundQuiet(); int q2silent=0; for(int i=0;i<200;i++){ long now=i*S/2; if(!q2.may(now)) q2silent++; q2.asked(now); if(i%18==0) q2.answered(); }
  DhGroundQuiet q3=new DhGroundQuiet(); for(int i=0;i<239;i++) q3.groundless(5*S,true); boolean g239=q3.may(5*S); q3.groundless(5*S,true); boolean g240=q3.may(5*S); boolean g240later=q3.may(15*S+1);
  DhGroundQuiet q4=new DhGroundQuiet(); for(int i=0;i<200;i++) q4.groundless(5*S,true); q4.groundless(5*S,false); for(int i=0;i<200;i++) q4.groundless(5*S,true); boolean mixed=q4.may(5*S);
  DhGroundQuiet q5=new DhGroundQuiet(); boolean idleOk=q5.may(0)&&q5.may(3600*S);
  // asks unanswered, then no asking for a minute: asking again is not met with silence
  DhGroundQuiet q6=new DhGroundQuiet(); q6.asked(0); q6.may(S); boolean resumed=q6.may(70*S); q6.asked(70*S); boolean resumed2=q6.may(71*S);
  System.out.println("QUIET silentAt="+silentAt+" backAt="+backAt+" answered="+q2silent+" g239="+g239+" g240="+g240+" g240later="+g240later+" mixed="+mixed+" idle="+idleOk+" silences="+q.silences+" resumed="+(resumed&&resumed2));
  // DH-B2-P0: RATE over the last ten seconds
  DhGroundRate r=new DhGroundRate(2); double[] r0=r.perSecond(); r.sample(0,0,0); double[] r1=r.perSecond();
  for(int i=1;i<=30;i++) r.sample(i*S, i*5L, i<=20? i*2L : 40L); double[] rr=r.perSecond(); r.forget(); r.sample(31*S,999,999); double[] rf=r.perSecond();
  System.out.println(String.format(Locale.ROOT,"RATE none=%.0f one=%.0f a=%.1f b=%.1f forgot=%.0f", r0[0], r1[0], rr[0], rr[1], rf[0]));
  // TILE
  long k=DhGroundTile.key(-5,7), k2=DhGroundTile.key(-(1<<29),(1<<29)-1);
  short[] h=new short[DhGroundTile.LATTICE*DhGroundTile.LATTICE]; Arrays.fill(h,(short)70); h[DhGroundTile.at(3,4)]=90; h[DhGroundTile.at(2,4)]=40; h[DhGroundTile.at(-1,0)]=-63; h[DhGroundTile.at(8,7)]=30;
  DhGroundTile tile=new DhGroundTile(-5,7,(short)63,(short)-64,h,new short[64]);
  System.out.println("TILE x="+DhGroundTile.keyX(k)+" z="+DhGroundTile.keyZ(k)+" x2="+DhGroundTile.keyX(k2)+" z2="+DhGroundTile.keyZ(k2)+" key="+(tile.key()==k)+" middle="+DhGroundTile.middle(-5,0)+","+DhGroundTile.middle(2,7)+","+DhGroundTile.middle(0,-1)
   +" foot="+tile.foot(3,4)+","+tile.foot(0,0)+","+tile.foot(7,7)+","+tile.foot(5,5)+" slots="+new HashSet<>(Arrays.asList(DhGroundTile.at(-1,-1),DhGroundTile.at(8,8),DhGroundTile.at(0,0))).size()+" last="+DhGroundTile.at(8,8));
  // cells without ground (the void): not drawn, and no reason to draw the one next to them down to the world's floor
  short[] hv=new short[DhGroundTile.LATTICE*DhGroundTile.LATTICE]; Arrays.fill(hv,(short)70); hv[DhGroundTile.at(4,3)]=DhGroundTile.NONE; hv[DhGroundTile.at(3,2)]=DhGroundTile.NONE;
  DhGroundTile tv=new DhGroundTile(0,0,(short)63,(short)-64,hv,new short[64]);
  short[] hn=new short[DhGroundTile.LATTICE*DhGroundTile.LATTICE]; Arrays.fill(hn,DhGroundTile.NONE); hn[DhGroundTile.at(-1,3)]=70;
  System.out.println("VOID foot="+tv.foot(3,3)+" has="+tv.has(4,3)+","+tv.has(3,3)+" empty="+tv.empty()+" allEmpty="+new DhGroundTile(0,0,(short)63,(short)-64,hn,new short[64]).empty());
  short[] h1=hn.clone(); h1[DhGroundTile.at(0,5)]=70;
  System.out.println("VOID1 empty="+new DhGroundTile(0,0,(short)63,(short)-64,h1,new short[64]).empty());
  // TRUTHCACHE (Fable 11-24): truth merged a sample at a time (a tile part truth, part rules), never back; bounded, the farthest
  // first; pushes at most 8 a second, a tile once while waiting; a restart forgets (the rules' colours again)
  DhGroundTruthCache tc=new DhGroundTruthCache(); int TS=DhGroundColours.SIDE*DhGroundColours.SIDE;
  int[] f1=new int[TS]; f1[0]=DhGroundTile.TRUTH_RGB|0x707070; boolean tg1=tc.merge(DhGroundTile.key(2,0,0),f1);
  int[] f2=new int[TS]; f2[5]=DhGroundTile.TRUTH_LEAVES; boolean tg2=tc.merge(DhGroundTile.key(2,0,0),f2);
  boolean tg3=tc.merge(DhGroundTile.key(2,0,0),new int[TS]);
  int[] tk=tc.get(DhGroundTile.key(2,0,0)); String tmixed=(tk[0]!=0)+","+(tk[5]!=0)+","+(tk[1]==0);
  boolean tnone=tc.merge(DhGroundTile.key(2,1,0),new int[TS]);
  for(int i=0;i<DhGroundTruthCache.MOST+100;i++){ int[] f=new int[TS]; f[0]=DhGroundTile.TRUTH_RGB|1; tc.merge(DhGroundTile.key(0,i,0),f); }
  int twent=tc.trim(new double[]{0},new double[]{0}); boolean tnear=tc.get(DhGroundTile.key(0,0,0))!=null, tfar=tc.get(DhGroundTile.key(0,DhGroundTruthCache.MOST+99,0))==null;
  DhGroundTruthCache.Pushes tpu=new DhGroundTruthCache.Pushes(); for(int i=0;i<30;i++) tpu.offer(i%20); long tp0=1_000_000_000L;
  int tpa=tpu.take(tp0).length, tpb=tpu.take(tp0).length, tpc=tpu.take(tp0+1_000_000_000L).length;
  tc.clear(); boolean trestart=tc.get(DhGroundTile.key(2,0,0))==null;
  System.out.println("TRUTHCACHE g="+tg1+","+tg2+","+tg3+" mixed="+tmixed+" none="+tnone+" went="+twent+" near="+tnear+" far="+tfar+" push="+tpa+","+tpb+","+tpc+" merged="+tpu.merged+" restart="+trestart);
  // DH-B2-P2: TIERS (four, PL-025 7c). Keys with a tier there and back; parent and children agree; the middle of a tile of each tier
  int keyBad=0; for(int tt=0;tt<4;tt++) for(int x=-3;x<=3;x++) for(int z=-3;z<=3;z++){ long kk=DhGroundTile.key(tt,x*1000-1,z*77+5);
   if(DhGroundTile.keyTier(kk)!=tt||DhGroundTile.keyX(kk)!=x*1000-1||DhGroundTile.keyZ(kk)!=z*77+5) keyBad++;
   if(tt>0) for(int c=0;c<4;c++){ if(DhGroundTile.parent(DhGroundTile.child(kk,c))!=kk) keyBad++; } }
  // (7d/7e: four bits of tier read unsigned, room for sixteen; keys of tiers 4 to 15 there and back, negative coordinates too; tier 8's 0,0 is not NONE_KEY)
  if(DhGroundTile.key(8,0,0)==DhGroundTile.NONE_KEY||DhGroundTile.key(15,-1,-1)!=DhGroundTile.NONE_KEY) keyBad++;
  for(int tt=4;tt<16;tt++) for(int x=-2;x<=2;x++){ long kk=DhGroundTile.key(tt,x*(1<<27)+x,-x*(1<<27)-3); if(DhGroundTile.keyTier(kk)!=tt||DhGroundTile.keyX(kk)!=x*(1<<27)+x||DhGroundTile.keyZ(kk)!=-x*(1<<27)-3) keyBad++; }
  Set<Long> kids=new HashSet<>(); for(int c=0;c<4;c++) kids.add(DhGroundTile.child(DhGroundTile.key(2,-1,3),c));
  System.out.println("TIERKEY bad="+keyBad+" kids="+kids.size()+" top="+(DhGroundTile.parent(DhGroundTile.key(DhGroundTile.TIERS-1,0,0))==DhGroundTile.NONE_KEY&&DhGroundTile.parent(DhGroundTile.key(3,0,0))!=DhGroundTile.NONE_KEY)+" centre="+(int)DhGroundTile.centre(2,-1)+","+(int)DhGroundTile.centre(1,3)+" far="+(int)DhGroundLane.far(DhGroundTile.key(1,2,0),0,100)+","+(int)DhGroundLane.far(DhGroundTile.key(3,-1,-1),-10,-10)+" sizes="+DhGroundTile.size(0)+"/"+DhGroundTile.cell(0)+"/"+DhGroundTile.size(3)+"/"+DhGroundTile.cell(3));
  // the lanes as configured by default: 0.5 x 0.3 km, 12 x 6 tiles of 128, 3.5 x 1.75 km, 7 x 3.5 km
  double[] ah={500,12*128,3500,7000}, hf={300,6*128,1750,3500};
  int twice2=0, overlap=0, holes2=0, multi=0, nearCoarse=0, farFine=0, most2=0; int[] tierN=new int[4]; boolean nearFirst=true;
  List<long[]> lanes=new ArrayList<>(); List<double[]> at=new ArrayList<>();
  for(int deg=0;deg<360;deg+=7){ double ux=Math.cos(Math.toRadians(deg)), uz=Math.sin(Math.toRadians(deg)), x=-777.3+deg*13, z=4321.9-deg*7;
   long[] w=DhGroundLane.tiers(x,z,250*ux,250*uz,ah,hf); lanes.add(w); at.add(new double[]{x,z}); Set<Long> set=new HashSet<>(); for(long kk:w) if(!set.add(kk)) twice2++; most2=Math.max(most2,w.length);
   if(deg==0){ for(long kk:w) tierN[DhGroundTile.keyTier(kk)]++; }
   if(w.length>0&&DhGroundTile.keyTier(w[0])!=0) nearFirst=false;
   for(long kk:w){ for(long pp=DhGroundTile.parent(kk); pp!=DhGroundTile.NONE_KEY; pp=DhGroundTile.parent(pp)) if(set.contains(pp)) overlap++; }
   for(double al=-300; al<=ah[3]-400; al+=37) for(double si=-(hf[3]-400); si<=hf[3]-400; si+=41){ double px=x+al*ux-si*uz, pz=z+al*uz+si*ux; int cov=0, tier=-1;
     for(int tt=0;tt<4;tt++){ int sz=DhGroundTile.size(tt); if(set.contains(DhGroundTile.key(tt,(int)Math.floor(px/sz),(int)Math.floor(pz/sz)))){ cov++; tier=tt; } }
     if(cov==0) holes2++; if(cov>1) multi++;
     if(al>=0&&al<=ah[0]-50&&Math.abs(si)<=hf[0]-50&&tier!=0) nearCoarse++;
     if((al>=ah[2]+800||Math.abs(si)>=hf[2]+800)&&tier!=3&&tier>=0) farFine++; } }
  System.out.println("TIERS twice="+twice2+" overlap="+overlap+" holes="+holes2+" multi="+multi+" nearCoarse="+nearCoarse+" farFine="+farFine+" most="+most2+" cells="+most2*64+" n="+tierN[0]+"/"+tierN[1]+"/"+tierN[2]+"/"+tierN[3]+" nearFirst="+nearFirst+" still="+DhGroundLane.tiers(0,0,0,0,ah,hf).length);
  // the 128-block tier alone (the finest lane empty, the coarser no bigger) gives what the one-tier lane gave
  double[] same={-1e6,14*128,14*128,14*128}, sameH={-1e6,6*128,6*128,6*128}; long[] one=DhGroundLane.wanted(64,64,250,0,6,14), three=DhGroundLane.tiers(64,64,250,0,same,sameH);
  int missing=0; Set<Long> s3=new HashSet<>(); for(long kk:three) s3.add(kk); for(long kk:one) if(!s3.contains(kk)) missing++;
  System.out.println("ONETIER missing="+missing);
  // MERGE: random tiles: every cell with ground in exactly one box, att its own top, the box's bottom no higher than the cell's, one kind a box
  Random rg=new Random(11); int mBad=0, mBoxes=0, mCells=0;
  for(int rep=0;rep<3000;rep++){ int nn=8; int[] top=new int[64], bot=new int[64], kind=new int[64]; boolean[] hh=new boolean[64]; int flat=rg.nextInt(4);
   for(int c=0;c<64;c++){ hh[c]=rg.nextInt(12)!=0; top[c]=flat==0?64:60+rg.nextInt(flat*2+1); bot[c]=top[c]-2-rg.nextInt(5); kind[c]=rg.nextInt(flat+1)==0?0:rg.nextInt(3); if(hh[c]) mCells++; }
   int[] mb=DhGroundMerge.merge(nn,top,bot,kind,hh,rep%3); int[] cov=new int[64]; mBoxes+=mb.length/6;
   for(int bq=0;bq<mb.length;bq+=6){ for(int i=mb[bq];i<mb[bq+2];i++) for(int j=mb[bq+1];j<mb[bq+3];j++){ int c=i*nn+j; cov[c]++; if(!hh[c]||top[c]!=mb[bq+4]||bot[c]<mb[bq+5]||kind[c]!=kind[mb[bq]*nn+mb[bq+1]]) mBad++; }
    int low=Integer.MAX_VALUE; for(int i=mb[bq];i<mb[bq+2];i++) for(int j=mb[bq+1];j<mb[bq+3];j++) low=Math.min(low,bot[i*nn+j]); if(low!=mb[bq+5]) mBad++; }
   for(int c=0;c<64;c++) if(hh[c]?cov[c]!=1:cov[c]!=0) mBad++; }
  int[] allSame=new int[64]; Arrays.fill(allSame,70); boolean[] allHas=new boolean[64]; Arrays.fill(allHas,true);
  System.out.println("MERGE bad="+mBad+" fewer="+(mBoxes<mCells)+" one="+(DhGroundMerge.merge(8,allSame,allSame.clone(),new int[64],allHas).length/6)+" round="+DhGroundMerge.round(-5,4)+","+DhGroundMerge.round(67,4)+","+DhGroundMerge.step(0)+DhGroundMerge.step(1)+DhGroundMerge.step(2)+DhGroundMerge.step(3));
  // BOXES: the default lanes over three kinds of land (sea, plain, mountains), 52 headings: boxes after merging, as DhGroundDraw makes them
  StringBuilder bx=new StringBuilder();
  for(int mode:new int[]{DhGroundMerge.ROWS,DhGroundMerge.FULL,DhGroundMerge.NONE}){ int[] wb=new int[3];
  for(int land=0;land<3;land++){ for(int hd=0;hd<lanes.size();hd++){ int total=0;
    for(long kk:lanes.get(hd)){ int tt=DhGroundTile.keyTier(kk), tx=DhGroundTile.keyX(kk), tz=DhGroundTile.keyZ(kk), step=DhGroundMerge.step(tt);
     short[] hs=new short[100]; for(int i=-1;i<=8;i++) for(int j=-1;j<=8;j++){ double wx=DhGroundTile.middle(tt,tx,i), wz=DhGroundTile.middle(tt,tz,j);
      double y= land==0? 40 : land==1? 66+3*Math.sin(wx/300)*Math.cos(wz/250)+1.2*Math.sin(wx/41+wz/53) : 95+55*Math.sin(wx/400)*Math.cos(wz/350)+14*Math.sin(wx/97+wz/131);
      hs[DhGroundTile.at(i,j)]=(short)Math.floor(y); }
     DhGroundTile tl=new DhGroundTile(tt,tx,tz,(short)63,(short)-64,hs,new short[64]);
     int[] top=new int[64], bot=new int[64], kind=new int[64]; boolean[] hh=new boolean[64];
     for(int i=0;i<8;i++) for(int j=0;j<8;j++){ int c=i*8+j; hh[c]=true; int y=tl.height(i,j), f=tl.foot(i,j);
      double wx=DhGroundTile.middle(tt,tx,i), wz=DhGroundTile.middle(tt,tz,j); int biome=(int)(Math.floorMod((long)Math.floor(wx/1500)*31+(long)Math.floor(wz/1500)*17,3));
      if(y<63){ top[c]=63; bot[c]=Math.min(f,61); kind[c]=9; } else { top[c]=DhGroundMerge.round(y,step); bot[c]=Math.min(f,top[c]-2); kind[c]=biome; } }
     total+=DhGroundMerge.merge(8,top,bot,kind,hh,tt==0?mode:DhGroundMerge.FULL).length/6; }
    wb[land]=Math.max(wb[land],total); } }
  System.out.println((mode==DhGroundMerge.ROWS?"BOXES":mode==DhGroundMerge.FULL?"BOXESFULL":"BOXESNONE")+" sea="+wb[0]+" plain="+wb[1]+" mountains="+wb[2]); }
  // DH-B2-P1/P2: GROUPS. What to do with a group; its cell; at most 64 groups for the default lanes
  long T=1_000_000_000L; StringBuilder gr=new StringBuilder();
  int[] dec={ DhGroundGroupRule.decide(10*T,true,true,true,true,0,0,0,0), DhGroundGroupRule.decide(10*T,true,false,false,false,0,0,0.6,0), DhGroundGroupRule.decide(10*T,false,false,true,false,0,0,0.6,0),
   DhGroundGroupRule.decide(10*T,true,false,false,false,0,0,0,20*T), DhGroundGroupRule.decide(10*T,true,false,false,false,0,0,0,0), DhGroundGroupRule.decide(10*T,true,false,true,true,0,10*T,0,0),
   DhGroundGroupRule.decide(10*T,false,false,true,false,0,10*T,0,0), DhGroundGroupRule.decide(10*T,false,false,true,false,3,10*T-T/2,0,0), DhGroundGroupRule.decide(10*T,false,false,true,false,3,9*T,0,0),
   DhGroundGroupRule.decide(10*T,false,false,true,false,0,10*T,0,0), DhGroundGroupRule.decide(10*T,true,false,true,false,0,10*T,0.49,9*T) };
  for(int dd:dec) gr.append(dd);
  long c0=DhGroundGroupRule.cell(DhGroundTile.key(0,7,-1)), c2=DhGroundGroupRule.cell(DhGroundTile.key(2,3,5));
  int mostCells=0; for(int deg=0;deg<360;deg+=7){ double ux=Math.cos(Math.toRadians(deg)), uz=Math.sin(Math.toRadians(deg)); Set<Long> cells=new HashSet<>();
   for(long kk:DhGroundLane.tiers(-777.3+deg*13,4321.9-deg*7,250*ux,250*uz,ah,hf)) cells.add(DhGroundGroupRule.cell(kk)); mostCells=Math.max(mostCells,cells.size()); }
  System.out.println("GROUPS decide="+gr+" ops="+DhGroundGroupRule.ops(2,true)+DhGroundGroupRule.ops(1,true)+DhGroundGroupRule.ops(1,false)+DhGroundGroupRule.ops(0,true)
   +" cell="+DhGroundTile.keyX(c0)+","+DhGroundTile.keyZ(c0)+","+DhGroundTile.keyX(c2)+","+DhGroundTile.keyZ(c2)+" cells="+mostCells);
  // QUEUE (FAR-MESH throughput 11-24): best first by where the camera is now (its way looked ahead, in tile sizes), withdrawn when left behind or not asked again for 10 s, the allowance spent when taken, bounded
  long S2=1_000_000_000L;
  DhGroundQueue qu1=new DhGroundQueue(); qu1.perSecond=qu1.first=1000; qu1.camera(-588,-512,100,0,0);
  long qFront=DhGroundTile.key(4,0,-1), qBehind=DhGroundTile.key(4,-2,-1); qu1.ask(qBehind,0); qu1.ask(qFront,0); boolean way=qu1.take(0)==qFront;
  DhGroundQueue qu2=new DhGroundQueue(); qu2.perSecond=qu2.first=1000; qu2.camera(0,0,0,0,0);
  long qFine=DhGroundTile.key(0,4,0), qCoarse=DhGroundTile.key(4,1,0); qu2.ask(qFine,0); qu2.ask(qCoarse,0); boolean sizes=qu2.take(0)==qCoarse;
  DhGroundQueue qu3=new DhGroundQueue(); qu3.perSecond=qu3.first=1000; qu3.camera(0,0,100,0,0);
  long qAhead=DhGroundTile.key(0,4,0), qBack=DhGroundTile.key(0,-6,0); qu3.ask(qBack,0); qu3.ask(qAhead,0); boolean nearFront=qu3.take(0)==qAhead;
  DhGroundQueue qu4=new DhGroundQueue(); qu4.perSecond=qu4.first=1000; qu4.camera(0,0,0,0,0);
  for(int i=-3;i<3;i++) for(int j=-3;j<3;j++) qu4.ask(DhGroundTile.key(0,i,j),0); int before4=qu4.size(); qu4.camera(5000,0,0,0,S2); qu4.tick(S2); int left=qu4.size();
  DhGroundQueue qu5=new DhGroundQueue(); qu5.camera(0,0,0,0,0); qu5.ask(DhGroundTile.key(0,0,0),0); qu5.ask(DhGroundTile.key(0,1,0),0); qu5.ask(DhGroundTile.key(0,1,0),8*S2); qu5.tick(11*S2);
  boolean stale=!qu5.has(DhGroundTile.key(0,0,0)) && qu5.has(DhGroundTile.key(0,1,0));
  DhGroundQueue qu6=new DhGroundQueue(); qu6.perSecond=qu6.first=10; qu6.camera(0,0,0,0,0); for(int i=0;i<40;i++) qu6.ask(DhGroundTile.key(0,i,0),0);
  int t0=0; while(qu6.take(0)!=DhGroundQueue.NONE) t0++; int t1=0; while(qu6.take(S2)!=DhGroundQueue.NONE) t1++;
  DhGroundQueue qu7=new DhGroundQueue(); qu7.camera(0,0,0,0,0); for(int i=0;i<DhGroundQueue.MOST+5;i++) qu7.ask(DhGroundTile.key(0,i%100-50,i/100-25),0); qu7.ask(DhGroundTile.key(0,0,0),0);
  DhGroundQueue qu8=new DhGroundQueue(); qu8.camera(0,0,0,0,0); long qFar=DhGroundTile.key(1,5,0); qu8.ask(qFar,0); for(int i=0;i<400;i++) qu8.ask(DhGroundTile.key(1,i%2-1,(i/2)%2-1),0); qu8.tick(S2);
  System.out.println("QUEUE way="+way+" sizes="+sizes+" nearFront="+nearFront+" before="+before4+" left="+left+" stale="+stale+" took="+t0+","+t1+" most="+qu7.size()+" nearKept="+qu7.has(DhGroundTile.key(0,0,0))+" reach="+qu8.has(qFar));
  {
  // CORNERS (v7 corner sampling, 11-25): tiles as the server makes them from one height function; 1e5 random shared tile edges
  // the same bits from both sides; a coarse tile's corners the same as the fine tile's at the same place; the surface at a corner
  // its sample and (four triangles) at a middle its middle; flat ground never four triangles
  Random cr=new Random(7); int edgeBad=0, ringBad=0, tierBad=0, vertBad=0, midBad=0, fans=0, flatFans=0;
  for(int cq=0;cq<100000;cq++){ int ct=cr.nextInt(9), tx=cr.nextInt(2000)-1000, tz=cr.nextInt(2000)-1000; boolean alongX=cr.nextBoolean();
   DhGroundTile cl=cornerTile(ct,tx,tz,false), cr2=alongX?cornerTile(ct,tx+1,tz,false):cornerTile(ct,tx,tz+1,false);
   double w=cq%4==0?cr.nextInt(DhGroundTile.N+1):cr.nextDouble()*DhGroundTile.N;
   double hl=alongX?DhGroundMeshMath.surfaceAt(cl,DhGroundTile.N,w):DhGroundMeshMath.surfaceAt(cl,w,DhGroundTile.N), hr=alongX?DhGroundMeshMath.surfaceAt(cr2,0,w):DhGroundMeshMath.surfaceAt(cr2,w,0);
   if(Double.doubleToLongBits(hl)!=Double.doubleToLongBits(hr)) edgeBad++;
   for(int rk=-1;rk<=DhGroundTile.N+1;rk++){ if(alongX){ if(cl.corner(DhGroundTile.N+1,rk)!=cr2.corner(1,rk) || cl.corner(DhGroundTile.N-1,rk)!=cr2.corner(-1,rk)) ringBad++; } else { if(cl.corner(rk,DhGroundTile.N+1)!=cr2.corner(rk,1) || cl.corner(rk,DhGroundTile.N-1)!=cr2.corner(rk,-1)) ringBad++; } }
   if(ct<8 && cq%10==0){ DhGroundTile p=cornerTile(ct+1,Math.floorDiv(tx,2),Math.floorDiv(tz,2),false); int ox=Math.floorMod(tx,2)*DhGroundTile.N/2, oz=Math.floorMod(tz,2)*DhGroundTile.N/2;
    for(int i=0;i<=DhGroundTile.N;i+=2) for(int j=0;j<=DhGroundTile.N;j+=2) if(DhGroundMeshMath.corner(cl,i,j)!=DhGroundMeshMath.corner(p,ox+i/2,oz+j/2)) tierBad++; }
   if(cq%10==0){ for(int i=0;i<=DhGroundTile.N;i++) for(int j=0;j<=DhGroundTile.N;j++) if(DhGroundMeshMath.surfaceAt(cl,i,j)!=cl.corner(i,j)+1) vertBad++;
    for(int i=0;i<DhGroundTile.N;i++) for(int j=0;j<DhGroundTile.N;j++) if(DhGroundMeshMath.fan(cl,i,j)){ fans++; if(Math.abs(DhGroundMeshMath.surfaceAt(cl,i+0.5,j+0.5)-DhGroundMeshMath.mid(cl,i,j))>1e-9) midBad++; }
    DhGroundTile f=cornerTile(ct,tx,tz,true); for(int i=0;i<DhGroundTile.N;i++) for(int j=0;j<DhGroundTile.N;j++) if(DhGroundMeshMath.fan(f,i,j)) flatFans++; }
  }
  System.out.println("CORNERS edgeBad="+edgeBad+" ringBad="+ringBad+" tierBad="+tierBad+" vertBad="+vertBad+" midBad="+midBad+" fans="+(fans>0)+" flatFans="+flatFans);
  }
  truthTest();
  truthDiskTest();
  splitTest();
  fineTest();
  // FAR-MESH: RINGS about the camera, 64 cells a ring: none twice, none in another, every place out to the top ring once, the finest ring finest; a camera high up starts coarser
  int rTwice=0, rOver=0, rHole=0, rMulti=0, rNearCoarse=0, rMost=0; double cxm=-1234.5, czm=8765.4;
  int RC=48; int rTop=0; while(rTop<DhGroundTile.TIERS-1 && (double)DhGroundTile.cell(rTop)*RC<64000) rTop++;
  for(int fromT=0;fromT<=2;fromT++){ double[] rad=DhGroundRings.radii(rTop+1,fromT,RC); long[] rk=DhGroundRings.tiers(cxm,czm,rad); rMost=Math.max(rMost,rk.length); Set<Long> rs=new HashSet<>();
   for(long kk:rk){ if(!rs.add(kk)) rTwice++; } for(long kk:rk) for(long pp=DhGroundTile.parent(kk); pp!=DhGroundTile.NONE_KEY; pp=DhGroundTile.parent(pp)) if(rs.contains(pp)) rOver++;
   double rrg=rad[rTop], ts=DhGroundTile.size(rTop)+300; for(double ax=-rrg+ts; ax<=rrg-ts; ax+=1997) for(double az=-rrg+ts; az<=rrg-ts; az+=2013){ int cov=0, tier=-1; for(int tt=0;tt<=rTop;tt++){ int sz=DhGroundTile.size(tt); if(rs.contains(DhGroundTile.key(tt,(int)Math.floor((cxm+ax)/sz),(int)Math.floor((czm+az)/sz)))){cov++;tier=tt;} } if(cov==0) rHole++; if(cov>1) rMulti++; }
   for(double ax=-200; ax<=200; ax+=37) for(double az=-200; az<=200; az+=41){ for(int tt=0;tt<=rTop;tt++){ int sz=DhGroundTile.size(tt); if(rs.contains(DhGroundTile.key(tt,(int)Math.floor((cxm+ax)/sz),(int)Math.floor((czm+az)/sz))) && tt!=Math.max(fromT,0)) rNearCoarse++; } } }
  System.out.println("RINGS twice="+rTwice+" over="+rOver+" holes="+rHole+" multi="+rMulti+" nearCoarse="+rNearCoarse+" most="+rMost+" verts="+rMost*64*4+" none="+DhGroundRings.tiers(0,0,new double[0]).length+" top="+rTop+" reach="+(int)DhGroundRings.radii(rTop+1,0,RC)[rTop]);
  // FAR-MESH: MESHMATH: water at sea, light within 0.55..1, flat ground lit the same everywhere, noise the same at the same world place, within -1..1
  short[] mh=new short[100]; Arrays.fill(mh,(short)80); mh[DhGroundTile.at(2,2)]=40; mh[DhGroundTile.at(5,5)]=DhGroundTile.NONE;
  DhGroundTile mt=new DhGroundTile(2,3,-4,(short)63,(short)-64,mh,new short[64]); float lmin=9,lmax=-9; for(int i=0;i<=8;i++) for(int j=0;j<=8;j++){ float lv=DhGroundMeshMath.light(mt,i,j); lmin=Math.min(lmin,lv); lmax=Math.max(lmax,lv);}
  double nmin=9,nmax=-9; boolean nsame=true; for(int i=0;i<2000;i++){ double nx=i*13.7-9000, nz=i*-7.1+300, v=DhGroundMeshMath.noise(nx,nz,32); nmin=Math.min(nmin,v); nmax=Math.max(nmax,v); if(v!=DhGroundMeshMath.noise(nx,nz,32)) nsame=false; }
  double cont=Math.abs(DhGroundMeshMath.noise(1024.0-1e-4,500.3,16)-DhGroundMeshMath.noise(1024.0+1e-4,500.3,16));
  System.out.println(String.format(Locale.ROOT,"MESHMATH sea=%.0f land=%.0f none=%s water=%s light=%.2f..%.2f flat=%.2f noise=%.2f..%.2f same=%s cont=%s", DhGroundMeshMath.height(mt,2,2), DhGroundMeshMath.height(mt,0,0), Double.isNaN(DhGroundMeshMath.height(mt,5,5)), DhGroundMeshMath.water(mt,2,2)+","+DhGroundMeshMath.water(mt,0,0), lmin, lmax, DhGroundMeshMath.light(mt,7,7), nmin, nmax, nsame, cont<1e-3));
  // FAR-MESH colour: codes there and back; heights between cell middles (exact at a middle); kinds: water by depth band, stone on a cliff, sand by the water, ground; high ground ground (11-24: snow is the biome's, on the server, not a height)
  byte cd=DhGroundColours.code(27,6); short[] ch=new short[100]; for(int i=-1;i<=8;i++) for(int j=-1;j<=8;j++) ch[DhGroundTile.at(i,j)]=(short)(i<=1?40:i==2?64:i<=4?66:i==5?120:200);
  DhGroundTile ct=new DhGroundTile(1,0,0,(short)63,(short)-64,ch,new short[64]); int[] kd=DhGroundColours.kinds(ct); int CS=DhGroundColours.SIDE;
  // (sand: the first land sample off the water of a gentle shore, 3 blocks a 16-block cell; Fable b 11-24: with the corners curved
  // the steep shore above (24 blocks in a cell) is drawn steep, too steep for a beach)
  short[] sh=new short[100]; for(int i=-1;i<=8;i++) for(int j=-1;j<=8;j++) sh[DhGroundTile.at(i,j)]=(short)(52+3*i);
  int[] skd=DhGroundColours.kinds(new DhGroundTile(1,0,0,(short)63,(short)-64,sh,new short[64])); int firstLand=0; while(firstLand<CS-1 && skd[firstLand*CS+16]>=DhGroundColours.WATER) firstLand++;
  String kinds=kd[0*CS+16]+","+skd[firstLand*CS+16]+","+kd[(3*4+2)*CS+16]+","+kd[(4*4+2)*CS+16]+","+kd[(7*4+1)*CS+16]+","+kd[(7*4+2)*CS+2];
  boolean tor=true; for(int tx=-40;tx<40;tx++){ int b0=DhGroundColours.texel(tx,512); if(b0%32!=0||b0+32>512) tor=false; for(int tx2=tx+1;tx2<tx+16;tx2++) if(DhGroundColours.texel(tx2,512)==b0) tor=false; }
  // the most of 2 x 2 sub-samples (a diagonal shore): water exactly where most sub-samples are under the sea (a tie: the middle)
  short[] dh=new short[100]; for(int i=-1;i<=8;i++) for(int j=-1;j<=8;j++) dh[DhGroundTile.at(i,j)]=(short)(i+j<=7?40:66);
  DhGroundTile dt=new DhGroundTile(1,0,0,(short)63,(short)-64,dh,new short[64]); int[] dk=DhGroundColours.kinds(dt); int majBad=0, mixd=0; double stq=1.0/(4*2);
  for(int si=0;si<CS;si++) for(int sj=0;sj<CS;sj++){ int wsub=0; for(int da=0;da<2;da++) for(int db=0;db<2;db++) if(DhGroundColours.water(DhGroundColours.height(dt,(si*2+da+0.5)*stq,(sj*2+db+0.5)*stq),63)) wsub++;
    if(wsub==1||wsub==3) mixd++; boolean wantWater=wsub>2||wsub==2&&DhGroundColours.water(DhGroundColours.height(dt,(si+0.5)/4,(sj+0.5)/4),63); if(wantWater!=(dk[si*CS+sj]>=DhGroundColours.WATER)) majBad++; }
  // tiers meet edge to edge (11-23): two tiles side by side agree on their shared corners; the band 1 on the box's edge, 0 from its width in; the coarser surface through its corners, straight between
  java.util.function.BiFunction<Integer,Integer,Short> fh=(x,z)->(short)(60+((x*7+z*13)%23));
  short[] ha=new short[100], hb=new short[100]; for(int i=-1;i<=8;i++) for(int j=-1;j<=8;j++){ ha[DhGroundTile.at(i,j)]=fh.apply(i,j); hb[DhGroundTile.at(i,j)]=fh.apply(i+8,j); }
  DhGroundTile ta=new DhGroundTile(1,0,0,(short)63,(short)-64,ha,new short[64]), tb3=new DhGroundTile(1,1,0,(short)63,(short)-64,hb,new short[64]); double seam=0;
  for(int j=0;j<=8;j++) seam=Math.max(seam,Math.abs(DhGroundMeshMath.corner(ta,8,j)-DhGroundMeshMath.corner(tb3,0,j)));
  double bEdge=DhGroundMeshMath.band(0,50,0,1000,0,1000,100), bIn=DhGroundMeshMath.band(150,500,0,1000,0,1000,100), bMid=DhGroundMeshMath.band(950,500,0,1000,0,1000,100);
  double sc=Math.abs(DhGroundMeshMath.surface(ta,3*16,5*16,false)-DhGroundMeshMath.corner(ta,3,5)), sl=Math.abs(DhGroundMeshMath.surface(ta,3*16+8,0,false)-(DhGroundMeshMath.corner(ta,3,0)+DhGroundMeshMath.corner(ta,4,0))/2);
  // (Fable b 11-24: a tile's corner (0, 0) the mean of its 4 cells (edge rows straight across); inside, Catmull-Rom through 4 x 4, within their range)
  double cm=Math.abs(DhGroundMeshMath.corner(ta,0,0)-((fh.apply(-1,-1)+1)+(fh.apply(0,-1)+1)+(fh.apply(-1,0)+1)+(fh.apply(0,0)+1))/4.0); // (the sea bed under water: the water is its own flat face)
  double[] crw={-1/16.0,9/16.0,9/16.0,-1/16.0}; double crs=0, crlo=1e9, crhi=-1e9;
  for(int a1=0;a1<4;a1++) for(int b1=0;b1<4;b1++){ double crv=fh.apply(1+a1,3+b1)+1; crs+=crw[a1]*crw[b1]*crv; crlo=Math.min(crlo,crv); crhi=Math.max(crhi,crv); }
  double ccr=Math.abs(DhGroundMeshMath.corner(ta,3,5)-Math.max(crlo,Math.min(crhi,crs)));
  System.out.println(String.format(Locale.ROOT,"SEAM same=%.4f edge=%.2f in=%.2f mid=%.2f corner=%.4f line=%.4f mean=%.4f curve=%.4f",seam,bEdge,bIn,bMid,sc,sl,cm,ccr));
  double[] pxPrev=new double[400], pzPrev=new double[400];
  // COVER (Fable 11-23 invariant): flying on and back (splits ahead, merges behind), tiles late in any order, tier buffers up late:
  // a place on screen never goes bare; stopped, what is drawn is exactly what is wanted
  { java.util.Random rnd=new java.util.Random(7); int topT=3; double[] radC=DhGroundRings.radii(topT+1,0,8);
    java.util.Set<Long> have=new java.util.HashSet<>(), drawnS=new java.util.HashSet<>(); java.util.List<java.util.Set<Long>> liveK=new java.util.ArrayList<>(); for(int qq=0;qq<=topT;qq++) liveK.add(new java.util.HashSet<>());
    double cx=0, cz=0; int bare=0, looked=0; java.util.Set<Long> wantedS=new java.util.HashSet<>(), splitS=new java.util.HashSet<>(); boolean[] was=null; double[] px=new double[400], pz=new double[400];
    for(int step=0;step<460;step++){
      if(step<200){ cx+=37; cz+=11; } else if(step<400){ cx-=29; cz-=17; }
      long[] keysC=DhGroundRings.tiers(cx,cz,radC); wantedS=new java.util.HashSet<>(); for(long kc:keysC) wantedS.add(kc);
      splitS=new java.util.HashSet<>(); for(long kc:keysC) for(long pc=DhGroundTile.parent(kc); pc!=DhGroundTile.NONE_KEY && DhGroundTile.keyTier(pc)<=topT && splitS.add(pc); pc=DhGroundTile.parent(pc)){}
      final java.util.Set<Long> wf=wantedS, sf=splitS, df=drawnS; have.removeIf(kc->!wf.contains(kc)&&!sf.contains(kc)&&!df.contains(kc));
      for(long kc:keysC) if(!have.contains(kc) && (step>=400 || rnd.nextInt(4)==0)) have.add(kc);
      java.util.function.LongPredicate liveP=kc->liveK.get(DhGroundTile.keyTier(kc)).contains(kc);
      drawnS=DhGroundCover.drawn(wantedS,splitS,have::contains,drawnS,liveP,topT);
      for(int qq=0;qq<=topT;qq++) if(step>=400 || rnd.nextInt(3)==0){ java.util.Set<Long> up=new java.util.HashSet<>(); for(long kc:drawnS) if(DhGroundTile.keyTier(kc)==qq) up.add(kc); liveK.set(qq,up); drawnS=DhGroundCover.drawn(wantedS,splitS,have::contains,drawnS,liveP,topT); }
      // places about the camera, well inside the outermost ring (it is whole only to R less half its tile): once on screen, still on screen
      boolean[] nowOn=new boolean[400]; double span=radC[topT]*0.45;
      for(int pi=0;pi<400;pi++){ double ppx=cx-span+2*span*((pi%20)+0.5)/20, ppz=cz-span+2*span*((pi/20)+0.5)/20; px[pi]=ppx; pz[pi]=ppz;
        for(int qq=0;qq<=topT && !nowOn[pi];qq++){ double sz=DhGroundTile.size(qq); if(liveK.get(qq).contains(DhGroundTile.key(qq,(int)Math.floor(ppx/sz),(int)Math.floor(ppz/sz)))) nowOn[pi]=true; } }
      if(was!=null) for(int pi=0;pi<400;pi++){ // the same world place last step, if still in the box now
        double ppx=pxPrev[pi], ppz=pzPrev[pi]; if(Math.abs(ppx-cx)>span||Math.abs(ppz-cz)>span||!was[pi]) continue; looked++; boolean on=false;
        for(int qq=0;qq<=topT && !on;qq++){ double sz=DhGroundTile.size(qq); if(liveK.get(qq).contains(DhGroundTile.key(qq,(int)Math.floor(ppx/sz),(int)Math.floor(ppz/sz)))) on=true; }
        if(!on) bare++; }
      was=nowOn; System.arraycopy(px,0,pxPrev,0,400); System.arraycopy(pz,0,pzPrev,0,400);
    }
    System.out.println("COVER bare="+bare+" looked="+looked+" settled="+drawnS.equals(wantedS)+" have="+have.size()+" wanted="+wantedS.size()); }
  { int fb=0; fb+=run(1,70,6); fb+=run(2,200,6); System.out.println("COVERFAST bare="+fb); }
  // AHEAD (server prefetch): nothing when slow; fast, only the finest three tiers, about where it will be 2 and 4 s on, sooner first
  { long[] slow=DhGroundAhead.keys(0,0,10,0,100,48,64); long[] fast=DhGroundAhead.keys(0,0,250,0,100,48,64); int far=0, coarse=0; boolean soonFirst=true;
    for(long kq:fast){ int tq=DhGroundTile.keyTier(kq); if(tq>2) coarse++; double cxq=DhGroundTile.centre(tq,DhGroundTile.keyX(kq)), czq=DhGroundTile.centre(tq,DhGroundTile.keyZ(kq));
      double d2=Math.max(Math.abs(cxq-500),Math.abs(czq)), d4=Math.max(Math.abs(cxq-1000),Math.abs(czq)); if(Math.min(d2,d4)>DhGroundTile.cell(tq)*48+DhGroundTile.size(tq)) far++; }
    if(fast.length>0){ int t0q=DhGroundTile.keyTier(fast[0]); double cq0=DhGroundTile.centre(t0q,DhGroundTile.keyX(fast[0])); if(Math.abs(cq0-500)>Math.abs(cq0-1000)) soonFirst=false; }
    double[] tOk=DhGroundAhead.trusted(0,0,100,-50,3000,4000,6144), tFar=DhGroundAhead.trusted(0,0,7000,0,250,0,6144), tNan=DhGroundAhead.trusted(0,0,Double.NaN,0,250,0,6144), tInf=DhGroundAhead.trusted(0,0,0,0,Double.POSITIVE_INFINITY,0,6144);
    String trust=(tOk!=null&&tOk[0]==100&&Math.abs(Math.hypot(tOk[2],tOk[3])-2000)<1e-6?"cut":"bad")+","+(tFar==null)+","+(tNan==null)+","+(tInf==null);
    System.out.println("AHEADTRUST "+"r="+trust);
    long behind=DhGroundTile.key(0,-10,0), ahead=DhGroundTile.key(0,14,0); long[] fr=DhGroundCover.byWay(new long[]{behind,ahead},0,0,250,0,0,1), plainOrder=DhGroundCover.byWay(new long[]{behind,ahead},0,0,250,0,0,-1);
    System.out.println("FRONT first="+(fr[0]==ahead?"ahead":"behind")+" plain="+(plainOrder[0]==ahead?"ahead":"behind"));
    System.out.println("AHEADKEYS slow="+slow.length+" fast="+fast.length+" far="+far+" coarse="+coarse+" soonFirst="+soonFirst); }
  // WATERFACE (Fable 11-23 invariant): the water face and the server's water from one rule: ground at the sea is water and under
  // the face, ground a block over is land and over it; a tile all at 62 is all water, all at 63 none
  { short[] w62=new short[100], w63=new short[100]; java.util.Arrays.fill(w62,(short)62); java.util.Arrays.fill(w63,(short)63);
    int[] k62=DhGroundColours.kinds(new DhGroundTile(1,0,0,(short)63,(short)-64,w62,new short[64])), k63=DhGroundColours.kinds(new DhGroundTile(1,0,0,(short)63,(short)-64,w63,new short[64]));
    int wat62=0, wat63=0; for(int v:k62) if(v>=DhGroundColours.WATER) wat62++; for(int v:k63) if(v>=DhGroundColours.WATER) wat63++;
    boolean under=62+1<DhGroundColours.waterFace(63), over=63+1>DhGroundColours.waterFace(63);
    System.out.println("WATERFACE all62="+wat62+" all63="+wat63+" under="+under+" over="+over+" rule="+(DhGroundColours.water(62,63)&&!DhGroundColours.water(63,63)&&!DhGroundColours.water(62.5,63))); }
  System.out.println("MAJORITY bad="+majBad+" mixed="+mixd);
  System.out.println(String.format(Locale.ROOT,"COLOURS code=%d,%d mid=%.1f,%.1f kinds=%s torus=%s uv=%.4f",DhGroundColours.palette(cd),DhGroundColours.kind(cd),DhGroundColours.height(ct,3.5,3.5),DhGroundColours.height(ct,4.0,3.5),kinds,tor,DhGroundColours.uv(-1,34,512)));
  // adaptive biomes: right everywhere at a straight edge and where every sample differs; few asks where all is one biome
  int[] bAsks=new int[1]; int[] bLine=DhGroundColours.biomes((si,sj)->{bAsks[0]++; return si+2*sj<41?7:9;}); int bWrong=0; for(int si=0;si<32;si++) for(int sj=0;sj<32;sj++) if(bLine[si*32+sj]!=(si+2*sj<41?7:9)) bWrong++;
  int lineAsks=bAsks[0]; bAsks[0]=0; int[] bOne=DhGroundColours.biomes((si,sj)->{bAsks[0]++; return 3;}); int oneAsks=bAsks[0]; boolean allOne=true; for(int v:bOne) if(v!=3) allOne=false;
  int[] bAll=DhGroundColours.biomes((si,sj)->si*64+sj); int allWrong=0; for(int si=0;si<32;si++) for(int sj=0;sj<32;sj++) if(bAll[si*32+sj]!=si*64+sj) allWrong++;
  // MAJBIOME (⑦): where corners differ, a sample is the most of its middle and quarters; blocks of one biome as before
  { int[] mb=DhGroundColours.biomes((si,sj)->si<16?1:2,(si,sj,kk)->si==14?2:(si<16?1:2)); int[] mu=DhGroundColours.biomes((si,sj)->5,(si,sj,kk)->9);
    boolean uni=true; for(int v:mu) if(v!=5) uni=false; System.out.println("MAJBIOME row14="+mb[14*32+3]+" row13="+mb[13*32+3]+" uniform="+uni); }
  // BIOMES4 (Fable 11-24): asked every fourth sample first; one biome all land: 81 asks; a river (water) across a block of
  // like corners still asked through; a straight edge exact
  int[] b4k=new int[1]; int[] land=new int[1024]; int[] b4one=DhGroundColours.biomes((si,sj)->{b4k[0]++; return 3;}, null, land); int b4oneAsks=b4k[0];
  int[] riv=new int[1024]; for(int si=0;si<32;si++) for(int sj=0;sj<32;sj++) if(si==6) riv[si*32+sj]=DhGroundColours.WATER;
  int[] b4r=DhGroundColours.biomes((si,sj)->si==6?8:3, null, riv); int rivWrong=0; for(int sj=0;sj<32;sj++) if(b4r[6*32+sj]!=8) rivWrong++;
  b4k[0]=0; int[] b4l=DhGroundColours.biomes((si,sj)->{b4k[0]++; return si+2*sj<41?7:9;}, null, land); int b4Wrong=0; for(int si=0;si<32;si++) for(int sj=0;sj<32;sj++) if(b4l[si*32+sj]!=(si+2*sj<41?7:9)) b4Wrong++;
  System.out.println("BIOMES4 oneAsks="+b4oneAsks+" river="+rivWrong+" line="+b4Wrong+" lineAsks="+b4k[0]);
  // MAJ3 (Fable 11-24): the majority from the 3 x 3 samples asked already, none at quarters: a one-sample fragment in a
  // mixed block goes; a straight edge stays where it is; neighbours over the tile's edge asked (a seam would not be)
  int[] mj=DhGroundColours.biomesMajority((si,sj)->si==8&&sj==8?5:si+2*sj<41?7:9); int mjFrag=mj[8*32+8]==5?1:0, mjEdge=0;
  for(int si=0;si<32;si++) for(int sj=0;sj<32;sj++){ int want=si+2*sj<41?7:9; if(Math.abs(si+2*sj-41)>3 && mj[si*32+sj]!=want) mjEdge++; }
  int[] mjAsk=new int[1]; DhGroundColours.biomesMajority((si,sj)->{ mjAsk[0]++; return si<0||si>=32?2:1; }); 
  System.out.println("MAJ3 frag="+mjFrag+" edge="+mjEdge+" asks="+mjAsk[0]);
  System.out.println("BIOMES wrong="+bWrong+" asks="+lineAsks+" one="+allOne+" oneAsks="+oneAsks+" allWrong="+allWrong);
  boolean threw=false; try{ new DhGroundTile(0,0,(short)0,(short)0,new short[99],new short[64]); }catch(IllegalArgumentException e){ threw=true; }
  System.out.println("SHAPE threw="+threw);
  // DISKCACHE (Fable 11-24 D): a tile back the k_same after a close and reopen; another stamp not read; a k_bad file a miss;
  // over the cap the least lately used file goes; nothing left but .bin files (no .tmp)
  try {
   java.nio.file.Path k_dd=java.nio.file.Files.createTempDirectory("dc");
   short[] k_dh=new short[DhGroundTile.LATTICE*DhGroundTile.LATTICE]; for(int i=0;i<k_dh.length;i++) k_dh[i]=(short)(i*3-40);
   short[] k_db=new short[64]; for(int i=0;i<64;i++) k_db[i]=(short)(i%5);
   byte[] k_dcol=new byte[DhGroundColours.SIDE*DhGroundColours.SIDE]; for(int i=0;i<k_dcol.length;i++) k_dcol[i]=(byte)(i%3);
   DhGroundTile k_dA=new DhGroundTile(3,-33,70,(short)63,(short)-64,k_dh,k_db,new short[]{4,5,6},k_dcol), k_dB=new DhGroundTile(2,5,6,(short)63,(short)-64,k_dh,k_db);
   DhGroundDiskCache k_c1=new DhGroundDiskCache(k_dd,77,1L<<30,x->{});
   boolean k_dmiss=k_c1.get(k_dA.key(),true)==null; k_c1.put(k_dA,true); k_c1.put(k_dB,false); k_c1.close();
   DhGroundDiskCache k_c2=new DhGroundDiskCache(k_dd,77,1L<<30,x->{});
   DhGroundTile k_gA=k_c2.get(k_dA.key(),true), k_gB=k_c2.get(k_dB.key(),false), k_gX=k_c2.get(k_dA.key(),false);
   boolean k_same=k_gA!=null&&java.util.Arrays.equals(k_gA.heights,k_dh)&&java.util.Arrays.equals(k_gA.biomes,k_db)&&java.util.Arrays.equals(k_gA.colours,k_dcol)&&java.util.Arrays.equals(k_gA.palette,new short[]{4,5,6})&&k_gA.tier==3&&k_gA.tx==-33&&k_gA.tz==70&&k_gB!=null&&k_gB.colours==null&&k_gX==null;
   k_c2.close();
   DhGroundDiskCache k_c3=new DhGroundDiskCache(k_dd,78,1L<<30,x->{}); boolean k_other=k_c3.get(k_dA.key(),true)==null&&k_c3.stale.get()>0; k_c3.close();
   java.nio.file.Path k_fa=k_dd.resolve(DhGroundDiskCache.region(k_dA.key(),true)); java.nio.file.Files.write(k_fa,new byte[]{1,2,3});
   DhGroundDiskCache k_c4=new DhGroundDiskCache(k_dd,77,1L<<30,x->{}); boolean k_bad=k_c4.get(k_dA.key(),true)==null; k_c4.close();
   java.nio.file.Path k_fb=k_dd.resolve(DhGroundDiskCache.region(k_dB.key(),false));
   boolean k_gone=!java.nio.file.Files.exists(k_fa); java.nio.file.Files.write(k_fa,new byte[5000]); java.nio.file.Files.setLastModifiedTime(k_fa,java.nio.file.attribute.FileTime.fromMillis(1000));
   DhGroundDiskCache k_c5=new DhGroundDiskCache(k_dd,77,java.nio.file.Files.size(k_fb)+100,x->{}); k_c5.trim(); boolean k_trimmed=!java.nio.file.Files.exists(k_fa)&&java.nio.file.Files.exists(k_fb); k_c5.close();
   boolean k_clean; try(var k_ls=java.nio.file.Files.list(k_dd)){ k_clean=k_ls.allMatch(k_q->k_q.toString().endsWith(".bin")); }
   System.out.println("DISKCACHE miss="+k_dmiss+" same="+k_same+" other="+k_other+" bad="+k_bad+" trimmed="+k_trimmed+" clean="+k_clean+" gone="+k_gone);
  } catch(Exception e){ System.out.println("DISKCACHE error="+e); }
 } }
"""

MUTATIONS = [
    ("a river inside a block of like corners not looked at", "if ((kinds[i * SIDE + j] >= WATER) != wet) {", "if (false) {", "DhGroundColours", "BIOMES4"),
    ("truth goes back to the rules", "if (was[i] == 0 && fresh[i] != 0) {", "if (fresh[i] != was[i]) {", "DhGroundTruthCache", "TRUTHCACHE"),
    ("pushes not limited", "int n = (int) Math.min(tokens, waiting.size());", "int n = waiting.size();", "DhGroundTruthCache", "TRUTHCACHE"),
    ("the nearest trimmed first", "(a, b) -> Double.compare(far[b], far[a])", "(a, b) -> Double.compare(far[a], far[b])", "DhGroundTruthCache", "TRUTHCACHE"),
    ("the lane is a tile narrower than asked", "Math.abs(side) > half + 0.5", "Math.abs(side) > half - 0.5", "DhGroundLane", "ASKEW"),
    ("the lane ends a tile short", "along > ahead + 0.5", "along > ahead - 0.5", "DhGroundLane", "ASKEW"),
    ("tiles are not put in order", "java.util.Arrays.sort(ranked, 0, n);", "", "DhGroundLane", "STRAIGHT"),
    ("rows laid along the lane and rounded (holes when askew)", "double dx = cx + i + 0.5 - px, dz = cz + j + 0.5 - pz, along = dx * ux + dz * uz, side = -dx * uz + dz * ux;",
     "double dx = Math.round((i * ux - j * uz)) + 0.5 + cx - px, dz = Math.round((i * uz + j * ux)) + 0.5 + cz - pz, along = i, side = j; if (true) { if (i < -1 || i > ahead || Math.abs(j) > half) continue; long rk = (long) ((i + 1) * 64 + Math.abs(j)); ranked[n++] = rk << 32 | (long) ((int) Math.round(i * ux - j * uz) + reach) << 16 | ((int) Math.round(i * uz + j * ux) + reach); continue; }",
     "DhGroundLane", "ASKEW"),
    ("a teleport counts as speed", "if (now - at[last] > GAP || dt > 0 && step / dt > JUMP || dt <= 0 && step > 64) forget();", "if (false) forget();", "DhGroundMotion", "TELEPORT"),
    ("a long pause counts as one journey", "now - at[last] > GAP || ", "", "DhGroundMotion", "STILL"),
    ("a place that stays the same is never taken down again (stopped is not seen)", "step < 1e-4 && now - at[last] < SAME", "step < 1e-4", "DhGroundMotion", "BUNCHED"),
    ("speed from one step, not over a stretch of time", "if (now - at[i] >= SPAN) break;", "break;", "DhGroundMotion", "BUNCHED"),
    ("a client does not start with a lane's worth", "if (at == Long.MIN_VALUE) have = Math.max(perSecond, first);", "if (at == Long.MIN_VALUE) have = perSecond;", "DhGroundBudget", "LANEBUDGET"),
    ("the lane's worth is filled up again", "else if (have < most) have = Math.min(most, have +", "else have = Math.max(have, have +", "DhGroundBudget", "LANEBUDGET"),
    ("silent after 240 unanswered asks, as before (not by time)", "if (owedSince != Long.MIN_VALUE && now - owedSince >= WINDOW) {", "if (false) {", "DhGroundQuiet", "QUIET"),
    ("silent after a long stop in asking", "if (now - lastAsked < WINDOW) silence(now);", "silence(now);", "DhGroundQuiet", "QUIET"),
    ("silent for a minute, as before", "QUIET = 10_000_000_000L;", "QUIET = 60_000_000_000L;", "DhGroundQuiet", "QUIET"),
    ("an answer does not end the waiting", "		owedSince = Long.MIN_VALUE;\n	}\n\n	/** A tile", "	}\n\n	/** A tile", "DhGroundQuiet", "QUIET"),
    ("the clock starts again at every ask", "if (owedSince == Long.MIN_VALUE) owedSince = now;", "owedSince = now;", "DhGroundQuiet", "QUIET"),
    ("a tile with ground does not end a run of groundless ones", "			groundless = 0;\n			return;", "			return;", "DhGroundQuiet", "QUIET"),
    ("rate a second counted wrongly", "double seconds = (at[head] - at[oldest]) / 1e9;", "double seconds = (at[head] - at[oldest]) / 1e9 + 1;", "DhGroundRate", "RATE"),
    ("rate from the first sample ever, not the last ten seconds", "int oldest = (head - (filled - 1) + ring.length) % ring.length;", "int oldest = (head - (filled - 1) + ring.length) % ring.length; if (filled == ring.length) return new double[] {7.5, 2, 0};", "DhGroundRate", "RATE"),
    # (not mutated: "split only by its own lane" and "top tiles only by their own middles" are the same as the rule whenever the lanes
    # grow with the tier, as DhGroundConfig makes them: a tile's middle in its lane puts its parent's middle in the parent's lane)
    ("tiles are never split (all coarse)", "if (in(c) || split(c)) return true;", "if (false) return true;", "DhGroundLane", "TIERS"),
    ("a split tile's four are not split further", "				for (int k = 0; k < 4; k++) emit(DhGroundTile.child(key, k), n);\n				return;", "				for (int k = 0; k < 4; k++) { long c = DhGroundTile.child(key, k); if (n[0] == keys.length) { keys = java.util.Arrays.copyOf(keys, n[0] * 2); ranked = java.util.Arrays.copyOf(ranked, n[0] * 2); } keys[n[0]] = c; ranked[n[0]] = n[0]; n[0]++; }\n				return;", "DhGroundLane", "TIERS"),
    ("a split tile is drawn too", "		if (split(key)) {\n				for", "		if (split(key)) { emit2(key, n);\n				for", "DhGroundLane", "TIERS"),
    ("children laid out wrongly", "return key(t - 1, keyX(key) * 2 + (k & 1), keyZ(key) * 2 + (k >> 1));", "return key(t - 1, keyX(key) * 2 + (k & 1), keyZ(key) * 2 + (k & 1));", "DhGroundTile", "TIERKEY"),
    ("tile x read without its sign", "return (int) (key << 64 - 2 * COORD_BITS >> 64 - COORD_BITS);", "return (int) (key << 64 - 2 * COORD_BITS >>> 64 - COORD_BITS);", "DhGroundTile", "TIERKEY"),
    ("merged across a change of top", "while (how != NONE && e < n && has[i * n + e] && top[i * n + e] == top[c] && kind[i * n + e] == kind[c]) e++;", "while (how != NONE && e < n && has[i * n + e] && kind[i * n + e] == kind[c]) e++;", "DhGroundMerge", "MERGE"),
    ("a row's box goes on under a run of another span", "if (how == FULL && b >= 0 && openEnd[j] == e && out[6 * b + 4] == top[c]", "if (how == FULL && b >= 0 && out[6 * b + 4] == top[c]", "DhGroundMerge", "MERGE"),
    ("a merged box's bottom is its first cell's", "for (int k = j + 1; k < e; k++) low = Math.min(low, bottom[i * n + k]);", "", "DhGroundMerge", "MERGE"),
    ("nothing merged down the rows", "if (how == FULL && b >= 0 && openEnd[j] == e", "if (false && b >= 0 && openEnd[j] == e", "DhGroundMerge", "BOXES"),
    ("queue ranks by the camera itself, not where it is going", "double ax = camX + wayX * LEAD, az = camZ + wayZ * LEAD;", "double ax = camX, az = camZ;", "DhGroundQueue", "QUEUE"),
    ("queue ranks in blocks, not its tier's tile sizes", "return Math.max(Math.abs(cx - ax), Math.abs(cz - az)) / DhGroundTile.size(t);", "return Math.max(Math.abs(cx - ax), Math.abs(cz - az));", "DhGroundQueue", "QUEUE"),
    ("tiles left behind kept", "return reach[t] > 0 && away(key, camX, camZ) > reach[t] + DhGroundTile.size(t);", "return false;", "DhGroundQueue", "QUEUE"),
    ("tiles not asked again kept", "if (now - e.getValue().asked > STALE_NS || gone(e.getKey())) {", "if (gone(e.getKey())) {", "DhGroundQueue", "QUEUE"),
    ("asked again, its time not renewed", "			e.asked = now;\n			return;", "			return;", "DhGroundQueue", "QUEUE"),
    ("no allowance", "if (pending.isEmpty() || !budget.take(now, perSecond, first)) return NONE;", "if (pending.isEmpty()) return NONE;", "DhGroundQueue", "QUEUE"),
    ("no bound on tiles kept", "if (pending.size() >= MOST && !dropWorst(key)) {", "if (false) {", "DhGroundQueue", "QUEUE"),
    ("a tier's reach shrunk by its stand-ins asked near", "reach[t] = Math.max(d, reach[t]);", "reach[t] = Math.max(d, reach[t] * 0.98);", "DhGroundQueue", "QUEUE"),
    ("an edge worked out by another formula on one side", "if (u == 0) return lerp(a, d, v);", "if (u == 0) return d + (1 - v) * (a - d);", "DhGroundMeshMath", "CORNERS"),
    ("corners the four cells' mean, not sampled", "		if (t.corners != null && i >= -1 && i <= DhGroundTile.N + 1 && j >= -1 && j <= DhGroundTile.N + 1) {", "		if (false) {", "DhGroundMeshMath", "CORNERS"),
    ("four triangles where the middle is near the mean", "return Math.abs(m - (a + b + d + e) / 4) > FAN_EPS * t.cell() / 8.0;", "return Math.abs(m - (a + b + d + e) / 4) < FAN_EPS * t.cell() / 8.0;", "DhGroundMeshMath", "CORNERS"),
    ("four triangles not through the middle", "if (v <= u && u + v <= 1) return a + (b - a) * (u - v) + (m - a) * 2 * v;", "if (v <= u && u + v <= 1) return a + (b - a) * (u - v) + (m - a) * v;", "DhGroundMeshMath", "CORNERS"),
    ("leaves taken for the ground", "			if (kd == LEAVES || kd == LOG) {", "			if (kd == LOG) {", "DhGroundSurfaceRule", "TRUTH"),
    ("snow on a canopy taken for the ground", "				if (under == LEAVES || under == LOG) continue;", "", "DhGroundSurfaceRule", "TRUTH"),
    ("a bridge taken for the ground", "if (air < n && kind[air] == AIR && top[air] - bottom[air] + 1 >= OVERHANG_AIR && air + 1 < n && ", "if (false && ", "DhGroundSurfaceRule", "TRUTH"),
    ("the ground over a cave taken for a bridge", "&& top[k] - bottom[last] + 1 <= OVERHANG_THICK) {", ") {", "DhGroundSurfaceRule", "TRUTH"),
    ("a ledge over a little air taken off the ground", "top[air] - bottom[air] + 1 >= OVERHANG_AIR", "top[air] - bottom[air] + 1 >= 2", "DhGroundSurfaceRule", "TRUTH"),
    ("a corner's ring not laid", "						if (i < -1 || i > n + 1) continue;", "						if (i < 0 || i > n) continue;", "DhGroundTruthApply", "TRUTH"),
    ("a worse source over a better one", "			if (c.from() > cornerFrom[k]) return;", "", "DhGroundTruthApply", "TRUTH"),
    ("rings never split", "				if (in(c) || split(c)) return true;", "				if (false) return true;", "DhGroundRings", "RINGS"),
    ("rings by the true distance, not the larger axis (corners left bare)", "return Math.max(Math.abs(DhGroundTile.centre(t, DhGroundTile.keyX(key)) - x), Math.abs(DhGroundTile.centre(t, DhGroundTile.keyZ(key)) - z));", "return Math.hypot(DhGroundTile.centre(t, DhGroundTile.keyX(key)) - x, DhGroundTile.centre(t, DhGroundTile.keyZ(key)) - z);", "DhGroundRings", "RINGS"),
    ("noise not smoothed (steps at every lattice point)", "double fx = x - ix, fz = z - iz, sx = fx * fx * (3 - 2 * fx), sz = fz * fz * (3 - 2 * fz);", "double fx = x - ix, fz = z - iz, sx = 0, sz = 0;", "DhGroundMeshMath", "MESHMATH"),
    ("water under the ground", "return Math.max(t.height(i, j) + 1, t.sea);", "return t.height(i, j) + 1;", "DhGroundMeshMath", "MESHMATH"),
    ("no stone on cliffs", "if (Math.sqrt(gx * gx + gz * gz) > 1.0) return STONE;", "if (false) return STONE;", "DhGroundColours", "COLOURS"),
    ("no sand on the shore", "if (water(hs[(a + da) * wide + b + db], t.sea)) return SAND;", "", "DhGroundColours", "COLOURS"),
    ("no stand-ins asked first (nearest first only)", "			if (n >= most) break;\n			if (have.test(k) || hadAbove(k, have) || hadBelow(k, have, 0)) continue;", "			if (true) break;\n			if (have.test(k) || hadAbove(k, have) || hadBelow(k, have, 0)) continue;", "DhGroundCover", "COVERFAST"),
    # (no mutation for the tier filter in DhGroundAhead: the rings asked for end at the finest three tiers already)
    ("a sample its middle alone where biomes meet", "		int[] v = {middle, sub.at(si, sj, 0), sub.at(si, sj, 1), sub.at(si, sj, 2), sub.at(si, sj, 3)};", "		int[] v = {middle, middle, middle, middle, middle};", "DhGroundColours", "MAJBIOME"),
    ("no weight for the near front", "			if (t <= fineTop && speed > 1 && Math.max(Math.abs(cx - x), Math.abs(cz - z)) <= FRONT && (cx - x) * vx + (cz - z) * vz >= 0) d *= 0.5;", "", "DhGroundCover", "FRONT"),
    ("a told camera far from the player trusted", "		if (Math.max(Math.abs(cx - px), Math.abs(cz - pz)) > reach) return null;", "", "DhGroundAhead", "AHEADTRUST"),
    ("a told camera not a number trusted", "		if (!Double.isFinite(cx) || !Double.isFinite(cz) || !Double.isFinite(vx) || !Double.isFinite(vz)) return null;", "", "DhGroundAhead", "AHEADTRUST"),
    ("prefetch where it is, not where it will be", "for (long k : DhGroundRings.tiers(x + vx * lead, z + vz * lead, radius))", "for (long k : DhGroundRings.tiers(x, z, radius))", "DhGroundAhead", "AHEADKEYS"),
    ("the server's water by its own number, not the face's", "		if (water(h, t.sea)) return WATER;", "		if (h + 1 < t.sea) return WATER;", "DhGroundColours", "WATERFACE"),
    ("a leaving tile goes before its place is live in others", "		d.addAll(stay);", "", "DhGroundCover", "COVER"),
    # (no mutation for "a split tile does not stand in": a split tile had was drawn before, and the leaving rule keeps it the same)
    ("live not asked: data there is enough", "if (d.contains(p) && live.test(p)) return true;", "if (d.contains(p)) return true;", "DhGroundCover", "COVER"),
    ("the band the wrong way round", "return Math.max(0, Math.min(1, 1 - e / width));", "return Math.max(0, Math.min(1, e / width));", "DhGroundMeshMath", "SEAM"),
    ("a corner not the mean of its four cells", "double sum = 0;\n		int k = 0;\n		for (int di = -1; di <= 0; di++)", "double sum = 0;\n		int k = 0;\n		for (int di = -1; di <= -1; di++)", "DhGroundMeshMath", "SEAM"),
    ("corners inside not curved", "double[] wi = i == 0 || i == DhGroundTile.N ? LINE : CURVE", "double[] wi = LINE", "DhGroundMeshMath", "SEAM"),
    ("a sample is its middle sub-sample, not the most of its 2 x 2", "if (2 * wet > all || 2 * wet == all && water(height(t, (si + 0.5) / SUB, (sj + 0.5) / SUB), t.sea)) best = WATER;", "if (wet > 0) best = WATER;", "DhGroundColours", "MAJORITY"),
    ("texture blocks not aligned to tiles", "return Math.floorMod(tileCoord * SIDE, tex);", "return Math.floorMod(tileCoord * SIDE + 7, tex);", "DhGroundColours", "COLOURS"),
    ("a block with unlike corners is not asked through", "if (c == corner[(a + 1) * l + b] && c == corner[a * l + b + 1] && c == corner[(a + 1) * l + b + 1]) {\n\t\t\t\t\tout[(si + 1) * SIDE + sj] = out[si * SIDE + sj + 1] = out[(si + 1) * SIDE + sj + 1] = c;\n\t\t\t\t} else {\n\t\t\t\t\tout[(si + 1) * SIDE + sj] = ask.at(si + 1, sj);\n\t\t\t\t\tout[si * SIDE + sj + 1] = ask.at(si, sj + 1);\n\t\t\t\t\tout[(si + 1) * SIDE + sj + 1] = ask.at(si + 1, sj + 1);\n\t\t\t\t\tif (sub != null)", "if (c == corner[(a + 1) * l + b] && c == corner[a * l + b + 1] && c == corner[(a + 1) * l + b + 1]) {\n\t\t\t\t\tout[(si + 1) * SIDE + sj] = out[si * SIDE + sj + 1] = out[(si + 1) * SIDE + sj + 1] = c;\n\t\t\t\t} else {\n\t\t\t\t\tout[(si + 1) * SIDE + sj] = c;\n\t\t\t\t\tout[si * SIDE + sj + 1] = ask.at(si, sj + 1);\n\t\t\t\t\tout[(si + 1) * SIDE + sj + 1] = ask.at(si + 1, sj + 1);\n\t\t\t\t\tif (sub != null)", "DhGroundColours", "BIOMES"),
    ("a block filled though its corners differ", "if (c == corner[(a + 1) * l + b] && c == corner[a * l + b + 1] && c == corner[(a + 1) * l + b + 1]) {\n\t\t\t\t\tout[(si + 1) * SIDE + sj] = out[si * SIDE + sj + 1] = out[(si + 1) * SIDE + sj + 1] = c;\n\t\t\t\t} else {\n\t\t\t\t\tout[(si + 1) * SIDE + sj] = ask.at(si + 1, sj);\n\t\t\t\t\tout[si * SIDE + sj + 1] = ask.at(si, sj + 1);\n\t\t\t\t\tout[(si + 1) * SIDE + sj + 1] = ask.at(si + 1, sj + 1);\n\t\t\t\t\tif (sub != null)", "if (c == corner[(a + 1) * l + b] || c == corner[a * l + b + 1]) {\n\t\t\t\t\tout[(si + 1) * SIDE + sj] = out[si * SIDE + sj + 1] = out[(si + 1) * SIDE + sj + 1] = c;\n\t\t\t\t} else {\n\t\t\t\t\tout[(si + 1) * SIDE + sj] = ask.at(si + 1, sj);\n\t\t\t\t\tout[si * SIDE + sj + 1] = ask.at(si, sj + 1);\n\t\t\t\t\tout[(si + 1) * SIDE + sj + 1] = ask.at(si + 1, sj + 1);\n\t\t\t\t\tif (sub != null)", "DhGroundColours", "BIOMES"),
    ("a group is made before it is full or the time is up", "if (pending > 0 && now - dirtySince < HOLD) return NOTHING;", "", "DhGroundGroupRule", "GROUPS"),
    ("loaded chunks under a group do not take it away", "if (loaded >= LOADED || now < awayUntil) return drawn ? TAKE_AWAY : NOTHING;", "if (now < awayUntil) return drawn ? TAKE_AWAY : NOTHING;", "DhGroundGroupRule", "GROUPS"),
    ("no hysteresis: made again at once after being taken away", "if (loaded >= LOADED || now < awayUntil)", "if (loaded >= LOADED)", "DhGroundGroupRule", "GROUPS"),
    ("making anew counts as one operation", "drawn ? 2 : 1;", "1;", "DhGroundGroupRule", "GROUPS"),
    ("cells by tile, not by place (tiers apart)", "Math.floorDiv(DhGroundTile.keyX(tile) * size, side), Math.floorDiv(DhGroundTile.keyZ(tile) * size, side)", "Math.floorDiv(DhGroundTile.keyX(tile), 8), Math.floorDiv(DhGroundTile.keyZ(tile), 8)", "DhGroundGroupRule", "GROUPS"),
    ("an idle client saves up without end", "double most = perSecond * 2.0;", "double most = perSecond * 2000.0;", "DhGroundBudget", "BUDGET"),
    ("nothing is taken from the allowance", "have -= 1;", "", "DhGroundBudget", "BUDGET"),
    ("the stamp not looked at", "in.readLong() != stamp", "in.readLong() == Long.MIN_VALUE", "DhGroundDiskCache", "DISKCACHE"),
    ("true heights: the stamp not looked at", "in.readInt() != VERSION || in.readLong() != stamp) {\n\t\t\t\t\tstale", "in.readInt() != VERSION) {\n\t\t\t\t\tstale", "DhGroundTruthDisk", "TRUTHDISK"),
    ("true heights: no water read back as a water face", "r.water[s] == Short.MIN_VALUE ? DhGroundSurfaceRule.NO_WATER : r.water[s]", "r.water[s]", "DhGroundTruthDisk", "TRUTHDISK"),
    ("fine: an edge's middle had by the cell north of it only", "		return split(i, j) || split(i, j - 1);", "		return split(i, j);", "DhGroundFine", "FINE"),
    ("fine: a far sample not escaped", "if (v != DhGroundTile.NONE && d > -128 && d < 128) out.writeByte(d);", "if (v != DhGroundTile.NONE) out.writeByte(d);", "DhGroundFine", "FINE"),
    ("fine: the edge rule's shore not looked at", "		if (lo < sea && hi >= sea) return true;", "", "DhGroundSplit", "FINE"),
    ("fine: the edge rule's ring one cell off", "int gx = tx * n + i, gz = tz * n + j;", "int gx = tx * n + i, gz = tz * n + j + (j < 0 ? 1 : 0);", "DhGroundSplit", "FINE"),
    ("fine: the shore inside a cell not asked", "		if (lo > sea + SHORE_NEAR || hi < sea - SHORE_NEAR) return false;", "		if (true) return false;", "DhGroundSplit", "FINE"),
    ("fine: a cached answer of another cell", "			long k = (long) gx << 32 | (gz & 0xFFFFFFFFL);", "			long k = (long) gx << 32;", "DhGroundSplit", "FINE"),
    ("fine: the level up at once", "return ++calm >= CALM ? new int[] {want, 0} : new int[] {level, calm};", "return new int[] {want, 0};", "DhGroundSplit", "FINE"),
    ("split: a tile's ring flags one cell off", "split(h, tx * n + i, tz * n + j, cell, t, shore, sea)", "split(h, tx * n + i + (i < 0 ? 1 : 0), tz * n + j, cell, t, shore, sea)", "DhGroundSplit", "SPLIT"),
    ("split: an edge's middle only for the cell's own split", "		return (south ? S : 0) | (east ? E : 0) | (north ? N : 0) | (west ? W : 0);", "		return 0;", "DhGroundSplit", "SPLIT"),
    ("split: a split cell's edges not all with middles", "		if (self) return S | E | N | W;", "		if (self) return S | E;", "DhGroundSplit", "SPLIT"),
    ("split: the fan's loop not closed", "			int r = (q + 1) % m;", "			int r = Math.min(q + 1, m - 1);", "DhGroundSplit", "SPLIT"),
    ("split: a fan cell's triangle turned the other way", "u1, v0, u1, v1, um, vm, u1, v1, u0, v1, um, vm", "u1, v1, u1, v0, um, vm, u1, v1, u0, v1, um, vm", "DhGroundSplit", "SPLIT"),
    ("true heights: the kept mark left on the flags read back", "r.flags[s] & 0x7F}", "r.flags[s] & ~KEPT}", "DhGroundTruthDisk", "TRUTHDISK"),
    ("true heights: tier 0's middles not kept", "if (ax % LATTICE == h && az % LATTICE == h)", "if (false)", "DhGroundTruthDisk", "TRUTHDISK"),
    ("true heights: nothing written on close", "				for (Object[] d : due) write((String) d[0], (byte[]) d[1]);\n				trim();", "				trim();", "DhGroundTruthDisk", "TRUTHDISK"),
    ("true heights: a region read on the caller's thread", "worker.execute(() -> load(name));\n\t\t\t\t\t} catch (java.util.concurrent.RejectedExecutionException e) {\n\t\t\t\t\t\tloading.remove(name);\n\t\t\t\t\t}\n\t\t\t\t}\n\t\t\t\treturn null;", "worker.execute(() -> load(name));\n\t\t\t\t\t} catch (java.util.concurrent.RejectedExecutionException e) {\n\t\t\t\t\t\tloading.remove(name);\n\t\t\t\t\t}\n\t\t\t\t}\n\t\t\t\ttry { wait(50); } catch (InterruptedException ie) {}\n\t\t\t\tr = regions.get(name);\n\t\t\t\tif (r == null) return null;", "DhGroundTruthDisk", "TRUTHDISK"),
    ("the most lately used trimmed first", "Long.compare(info.get(a)[1], info.get(b)[1])", "Long.compare(info.get(b)[1], info.get(a)[1])", "DhGroundDiskCache", "DISKCACHE"),
    ("nothing written on close", "					write((String) d[0], r);\n				}\n				trim();", "				}\n				trim();", "DhGroundDiskCache", "DISKCACHE"),
    ("a cell is not drawn down to a lower one next to it (gaps on a slope)", "if (has(i - 1, j)) low = Math.min(low, height(i - 1, j));", "", "DhGroundTile", "TILE"),
    ("a cell is drawn down below the world", "return Math.max(floor, low - 2);", "return low - 2;", "DhGroundTile", "TILE"),
    ("a cell next to the void is drawn down to the world's floor", "if (has(i + 1, j)) low = Math.min(low, height(i + 1, j));", "low = Math.min(low, height(i + 1, j));", "DhGroundTile", "VOID"),
    ("a tile with one cell of ground counts as empty", "for (int i = 0; i < N; i++) for (int j = 0; j < N; j++) if (has(i, j)) return false;", "for (int i = 1; i < N; i++) for (int j = 0; j < N; j++) if (has(i, j)) return false;", "DhGroundTile", "VOID"),
]


def run(sources, focus=None):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        print("SKIP probe: no JDK")
        return None
    with tempfile.TemporaryDirectory() as t:
        t = Path(t)
        d = t / "src/com/yourname/radaraddon/dhground"
        d.mkdir(parents=True)
        for name, text in sources.items():
            (d / (name + ".java")).write_text(text, encoding="utf-8")
        (d / "Probe.java").write_text(PROBE, encoding="utf-8")
        try:
            r = subprocess.run([javac, "-encoding", "UTF-8", "-proc:none", "-nowarn", "-d", str(t / "out")] + [str(x) for x in d.glob("*.java")], capture_output=True, text=True, timeout=120)
            if r.returncode != 0:
                return "COMPILE " + r.stderr[-2000:]
            r = subprocess.run([java, "-Djava.io.tmpdir=" + str(t), "-cp", str(t / "out"), "com.yourname.radaraddon.dhground.Probe"] + ([focus] if focus else []), capture_output=True, text=True, timeout=120)
            return r.stdout + ("\nRUN " + r.stderr[-1500:] if r.returncode != 0 else "")
        except subprocess.TimeoutExpired as exc:
            return "\nRUN timeout in " + str(exc.cmd[0])


def field(out, line, key):
    for row in out.splitlines():
        if row.startswith(line + " "):
            for part in row.split()[1:]:
                k, _, v = part.partition("=")
                if k == key:
                    return v
    return None


def verdicts(out, only=None):
    f = lambda line, key: field(out, line, key)
    num = lambda line, key: float(f(line, key) or "nan")
    checks = {
        "STRAIGHT": lambda: f("STRAIGHT", "n") == "12" and f("STRAIGHT", "distinct") == "12" and f("STRAIGHT", "behind") == "true" and f("STRAIGHT", "far") == "true" and f("STRAIGHT", "tooFar") == "false"
        and f("STRAIGHT", "tooWide") == "false" and f("STRAIGHT", "nearFirst") == "true" and f("STRAIGHT", "middleFirst") == "true",
        "ASKEW": lambda: f("ASKEW", "holes") == "0" and f("ASKEW", "twice") == "0" and f("ASKEW", "outside") == "0" and 190 <= num("ASKEW", "most") <= 230 and f("ASKEW", "still") == "0",
        "ORDER": lambda: f("ORDER", "bad") == "0" and f("ORDER", "away") == "10" and f("ORDER", "awayNeg") == "0",
        "FLY": lambda: f("FLY", "vx") == "250" and f("FLY", "vz") == "-50" and f("FLY", "speed") == "255",
        "BUNCHED": lambda: num("BUNCHED", "worst") <= 45 and f("BUNCHED", "stopped") == "0",
        "TELEPORT": lambda: f("TELEPORT", "after") == "0" and f("TELEPORT", "after2") == "0" and f("TELEPORT", "later") == "100",
        "STILL": lambda: f("STILL", "speed") == "0",
        "LANEBUDGET": lambda: f("LANEBUDGET", "lane") == "208" and f("LANEBUDGET", "idle") == "120" and f("LANEBUDGET", "small") == "60" and f("LANEBUDGET", "partLater") == "120",
        "QUIET": lambda: f("QUIET", "silentAt") == "20" and f("QUIET", "backAt") == "40" and f("QUIET", "answered") == "0" and f("QUIET", "g239") == "true" and f("QUIET", "g240") == "false"
        and f("QUIET", "g240later") == "true" and f("QUIET", "mixed") == "true" and f("QUIET", "idle") == "true" and f("QUIET", "silences") == "1" and f("QUIET", "resumed") == "true",
        "RATE": lambda: f("RATE", "none") == "0" and f("RATE", "one") == "0" and f("RATE", "a") == "5.0" and f("RATE", "b") == "0.0" and f("RATE", "forgot") == "0",
        "BUDGET": lambda: f("BUDGET", "first") == "60" and f("BUDGET", "half") == "30" and f("BUDGET", "idle") == "120" and f("BUDGET", "back") == "0",
        "TILE": lambda: f("TILE", "x") == "-5" and f("TILE", "z") == "7" and f("TILE", "x2") == "-536870912" and f("TILE", "z2") == "536870911" and f("TILE", "key") == "true"
        and f("TILE", "middle") == "-632,376,-8" and f("TILE", "foot") == "38,-64,28,68" and f("TILE", "slots") == "3" and f("TILE", "last") == "99",
        "SHAPE": lambda: f("SHAPE", "threw") == "true",
        "SEAM": lambda: f("SEAM", "same") == "0.0000" and f("SEAM", "edge") == "1.00" and f("SEAM", "in") == "0.00" and f("SEAM", "mid") == "0.50" and f("SEAM", "corner") == "0.0000" and f("SEAM", "line") == "0.0000" and f("SEAM", "mean") == "0.0000" and f("SEAM", "curve") == "0.0000",
        "COVERFAST": lambda: f("COVERFAST", "bare") == "0",
        "WATERFACE": lambda: f("WATERFACE", "all62") == "1024" and f("WATERFACE", "all63") == "0" and f("WATERFACE", "under") == "true" and f("WATERFACE", "over") == "true" and f("WATERFACE", "rule") == "true",
        "AHEADTRUST": lambda: f("AHEADTRUST", "r") == "cut,true,true,true",
        "FRONT": lambda: f("FRONT", "first") == "ahead" and f("FRONT", "plain") == "behind",
        "AHEADKEYS": lambda: f("AHEADKEYS", "slow") == "0" and int(f("AHEADKEYS", "fast") or 0) > 50 and f("AHEADKEYS", "far") == "0" and f("AHEADKEYS", "coarse") == "0" and f("AHEADKEYS", "soonFirst") == "true",
        "COVER": lambda: f("COVER", "bare") == "0" and int(f("COVER", "looked") or 0) > 10000 and f("COVER", "settled") == "true",
        "MAJORITY": lambda: f("MAJORITY", "bad") == "0" and int(f("MAJORITY", "mixed") or 0) > 4,
        "MAJBIOME": lambda: f("MAJBIOME", "uniform") == "true" and f("MAJBIOME", "row13") == "1" and f("MAJBIOME", "row14") == "2",
        "BIOMES4": lambda: f("BIOMES4", "oneAsks") == "81" and f("BIOMES4", "river") == "0" and f("BIOMES4", "line") == "0" and int(f("BIOMES4", "lineAsks") or 9999) < 400,
        "MAJ3": lambda: f("MAJ3", "frag") == "0" and f("MAJ3", "edge") == "0" and int(f("MAJ3", "asks") or 0) >= 289,
        "BIOMES": lambda: f("BIOMES", "wrong") == "0" and f("BIOMES", "allWrong") == "0" and f("BIOMES", "one") == "true" and f("BIOMES", "oneAsks") == "289" and int(f("BIOMES", "asks") or 9999) < 500,
        "COLOURS": lambda: f("COLOURS", "code") == "27,6" and f("COLOURS", "mid") == "65.0,64.0" and f("COLOURS", "torus") == "true" and f("COLOURS", "uv") == "1.0039" and f("COLOURS", "kinds") == "6,1,0,3,0,0",
        "RINGS": lambda: f("RINGS", "twice") == "0" and f("RINGS", "over") == "0" and f("RINGS", "holes") == "0" and f("RINGS", "multi") == "0" and f("RINGS", "nearCoarse") == "0" and num("RINGS", "verts") <= 300000 and f("RINGS", "none") == "0" and f("RINGS", "top") == "8" and num("RINGS", "reach") >= 64000,
        "MESHMATH": lambda: f("MESHMATH", "sea") == "63" and f("MESHMATH", "land") == "81" and f("MESHMATH", "none") == "true" and f("MESHMATH", "water") == "true,false" and f("MESHMATH", "light") >= "0.55" and f("MESHMATH", "same") == "true" and f("MESHMATH", "cont") == "true",
        "CORNERS": lambda: f("CORNERS", "edgeBad") == "0" and f("CORNERS", "ringBad") == "0" and f("CORNERS", "tierBad") == "0" and f("CORNERS", "vertBad") == "0" and f("CORNERS", "midBad") == "0" and f("CORNERS", "fans") == "true" and f("CORNERS", "flatFans") == "0",
        "TRUTH": lambda: f("TRUTH", "rule") == "70,70/2,70/8,57/63/1,49/63/5,70/4,85/0,70/0,147/2" and f("TRUTH", "laid") == "true" and f("TRUTH", "notLaid") == "0" and f("TRUTH", "edgeAfter") == "0" and f("TRUTH", "changed") == "true" and f("TRUTH", "worse") == "0",
        "QUEUE": lambda: f("QUEUE", "way") == "true" and f("QUEUE", "sizes") == "true" and f("QUEUE", "nearFront") == "true" and f("QUEUE", "before") == "36" and f("QUEUE", "left") == "0"
        and f("QUEUE", "stale") == "true" and f("QUEUE", "took") == "10,10" and f("QUEUE", "most") == "4096" and f("QUEUE", "nearKept") == "true" and f("QUEUE", "reach") == "true",
        "GROUPS": lambda: f("GROUPS", "decide") == "02020110111" and f("GROUPS", "ops") == "1210" and f("GROUPS", "cell") == "0,-1,0,1" and num("GROUPS", "cells") <= 64,
        "TIERKEY": lambda: f("TIERKEY", "bad") == "0" and f("TIERKEY", "kids") == "4" and f("TIERKEY", "top") == "true" and f("TIERKEY", "centre") == "-128,448" and f("TIERKEY", "far") == "256,0" and f("TIERKEY", "sizes") == "64/8/512/64",
        "TIERS": lambda: f("TIERS", "twice") == "0" and f("TIERS", "overlap") == "0" and f("TIERS", "holes") == "0" and f("TIERS", "multi") == "0" and f("TIERS", "nearCoarse") == "0" and f("TIERS", "farFine") == "0"
        and f("TIERS", "nearFirst") == "true" and f("TIERS", "still") == "0",
        "MERGE": lambda: f("MERGE", "bad") == "0" and f("MERGE", "fewer") == "true" and f("MERGE", "one") == "1" and f("MERGE", "round") == "-8,64,1248",
        "BOXES": lambda: num("BOXES", "sea") <= 27000 and num("BOXES", "plain") <= 27000 and num("BOXES", "mountains") <= 27000,
        "ONETIER": lambda: f("ONETIER", "missing") == "0",
        "TRUTHCACHE": lambda: f("TRUTHCACHE", "g") == "true,true,false" and f("TRUTHCACHE", "mixed") == "true,true,true" and f("TRUTHCACHE", "none") == "false" and f("TRUTHCACHE", "went") == "511"
        and f("TRUTHCACHE", "near") == "true" and f("TRUTHCACHE", "far") == "true" and f("TRUTHCACHE", "push") == "8,0,8" and f("TRUTHCACHE", "merged") == "10" and f("TRUTHCACHE", "restart") == "true",
        "FINE": lambda: f("FINE", "roundTrip") == "0" and f("FINE", "flags") == "0" and f("FINE", "edge") == "0" and f("FINE", "shared") == "true" and f("FINE", "level") == "0,0,2,1,0" and f("FINE", "edgeRule") == "0" and f("FINE", "edgeSome") == "true" and f("FINE", "cache") == "0" and f("FINE", "needMissing") == "0" and f("FINE", "insideShore") == "true" and f("FINE", "cornerWet") == "true" and f("FINE", "ringOracle") == "true" and f("FINE", "exact") == "true",
        "SPLIT": lambda: f("SPLIT", "badArea") == "0" and f("SPLIT", "neg") == "0" and f("SPLIT", "inner") == "0" and f("SPLIT", "differ") == "0" and f("SPLIT", "ringDiffer") == "0" and f("SPLIT", "selfMask") == "15" and f("SPLIT", "midShare") == "true" and f("SPLIT", "templates") == "33",
        "TRUTHDISK": lambda: f("TRUTHDISK", "first") == "true" and f("TRUTHDISK", "early") == "false" and f("TRUTHDISK", "back") == "70/62/1,50/none/4,33/none/0,-40/-41/2" and f("TRUTHDISK", "off") == "true" and f("TRUTHDISK", "lazy") == "true" and f("TRUTHDISK", "other") == "true" and f("TRUTHDISK", "tmp") == "0",
        "DISKCACHE": lambda: f("DISKCACHE", "miss") == "true" and f("DISKCACHE", "same") == "true" and f("DISKCACHE", "other") == "true" and f("DISKCACHE", "bad") == "true" and f("DISKCACHE", "trimmed") == "true" and f("DISKCACHE", "clean") == "true" and f("DISKCACHE", "gone") == "true",
        "VOID": lambda: f("VOID", "foot") == "68" and f("VOID", "has") == "false,true" and f("VOID", "empty") == "false" and f("VOID", "allEmpty") == "true" and f("VOID1", "empty") == "false",
    }

    return {key: fn() for key, fn in checks.items() if only is None or key == only}


parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--anchor-only", action="store_true", help="check every mutation anchor without compiling")
parser.add_argument("--baseline-only", action="store_true", help="run unmodified Java probe only")
parser.add_argument("--mutation", action="append", default=[], help="only run mutations matching any case-insensitive name/group substring")
parser.add_argument("--list-mutations", action="store_true")
parser.add_argument("--focused", action="store_true", help="run only independent target probes when supported; baseline still full")
parser.add_argument("--shard", default="1/1", help="one-based shard index/count (stable original mutation indices)")
args = parser.parse_args()
sources = {n: (DIR / (n + ".java")).read_text(encoding="utf-8") for n in NAMES}
try:
    shard, shards = map(int, args.shard.split("/"))
    if not 1 <= shard <= shards: raise ValueError()
except ValueError:
    parser.error("--shard must be INDEX/COUNT, with 1 <= INDEX <= COUNT")
selected = [m for i,m in enumerate(MUTATIONS) if i % shards == shard-1 and
            (not args.mutation or any(q.lower() in (m[0]+" "+m[3]+" "+m[4]).lower() for q in args.mutation))]
if not selected:
    parser.error("no mutations matched")
if args.list_mutations:
    for what, _, _, name, line in selected: print(name, line, what)
    sys.exit(0)
if args.anchor_only:
    for what, old, new, name, line in selected:
        count = sources[name].count(old)
        check(count == 1 and old != new, f"mutation '{what}': anchor count {count}, expected 1 and changed replacement")
    print(("PASS" if FAIL == 0 else "FAIL"), "mutation anchors", PASS, "passed,", FAIL, "failed")
    sys.exit(1 if FAIL else 0)
out = run(sources)
if out is None:
    print("FAIL baseline: Java JDK is required")
    sys.exit(1)
if out.startswith("COMPILE") or "\nRUN " in out:
    print(out)
    print("FAIL baseline compilation or execution")
    sys.exit(1)
if out is not None:
    print(out)
    check(not out.startswith("COMPILE") and "\nRUN " not in out, "the classes compile on their own (no game types) and the probe runs")
    v = verdicts(out)
    names = {
        "STRAIGHT": "a lane straight along the grid: every tile of it once, nearest row first, the middle of a row before its sides",
        "ASKEW": "a lane any way across the grid (52 headings): no holes, no tile twice, none outside it; nothing when standing still",
        "ORDER": "askew too, what is nearer along the way comes first; distance in tiles",
        "FLY": "speed and heading from places by the clock",
        "BUNCHED": "places that are a frame's (stale, and by a changing time): the speed stays near the true one; stopped is stopped",
        "TELEPORT": "a teleport is no speed, and what was before it is forgotten",
        "STILL": "a long pause is not one journey",
        "LANEBUDGET": "DH-B2-P0: a lane's worth to begin with (take-off is not turned away), never filled beyond two seconds' worth again",
        "QUIET": "DH-B2-P0: silent only after 10 s with asks out and no answer, and only for 10 s; an answer in time keeps it asking; 240 groundless answers running",
        "RATE": "DH-B2-P0: counts a second over the last ten seconds only",
        "BUDGET": "a second's worth at once, then at the rate, never more than two seconds' worth saved up; a clock that steps back gives nothing",
        "TILE": "tile keys there and back (negative, extreme), the middle of a cell, how far down a cell is drawn (never below the world)",
        "SHAPE": "a tile of the wrong size is refused",
        "SEAM": "FAR-MESH tiers edge to edge (11-23): tiles side by side agree on shared corners; a tile corner the mean of its 4 cells, inside Catmull-Rom (Fable b 11-24); the band 1 on the edge, 0 from its width in; the coarser surface through its corners, straight between",
        "FRONT": "PL-025 ⑤: the finest tiers' tiles within 1 km in front of the camera come before nearer ones behind it",
        "AHEADTRUST": "a told camera is untrusted (Fable 11-23): out of range or not a number is ignored, the way cut to 2000 blocks a second",
        "AHEADKEYS": "server prefetch: nothing when slow; fast, only the finest three tiers, about where it will be 2 and 4 s on, the sooner first",
        "WATERFACE": "FAR-MESH (Fable 11-23): the water face and the server's water from one rule: ground at the sea water and under the face, a block over land and over it",
        "COVERFAST": "FAR-MESH (bench 11-23): asking few, answers late or dropped, buffers up late, flying at two speeds: never a place near the camera without a live tile (stand-ins asked first)",
        "COVER": "FAR-MESH (Fable 11-23): flying on and back, tiles and tier buffers late: no place on screen ever goes bare; stopped, exactly the wanted tiles drawn",
        "MAJORITY": "FAR-MESH colour (Fable 11-23): a sample is the most of its 2 x 2 sub-samples (water or land along a diagonal shore; a tie by the middle)",
        "MAJBIOME": "PL-025 ⑦: where biomes meet a sample is the most of its middle and quarters; blocks of one biome untouched",
        "BIOMES4": "FAR-MESH biomes from every fourth sample (Fable 11-24, 135 us an ask): 81 asks where it is one biome on land; a river across a block of like corners still asked through; a straight edge exact",
        "MAJ3": "FAR-MESH coarse tiers' biome majority from the 3 x 3 samples asked already (Fable 11-24): a one-sample fragment goes, an edge stays, no quarters asked",
        "BIOMES": "FAR-MESH biomes adaptive (Fable 11-23): exact along a biome edge and where every sample differs; 289 asks, not 1024, where it is all one biome",
        "COLOURS": "FAR-MESH colour: codes there and back; heights as the mesh draws them (corners, its two triangles); deep water, shore sand, ground, cliff stone, no snow from height alone; tiles' texture blocks aligned and never shared within 16 tiles",
        "RINGS": "FAR-MESH: rings of 48 cells about the camera (from tier 0, 1, 2) out past 64 km: no tile twice or in another, every place covered once, the finest drawn tier under the camera; at most 300 000 surface vertices (skirts only where a ring ends)",
        "MESHMATH": "FAR-MESH: water at sea level, ground a block over its top, none where there is no ground; noise the same at the same place and continuous",
        "CORNERS": "FAR-MESH v7 corner sampling (11-25): 1e5 random shared tile edges the same bits from both tiles; a coarse tile's corners those of the fine tile at the same place; the surface at a corner its sample, at a four-triangle cell's middle its middle; flat ground never four triangles",
        "TRUTH": "FM2-1b (11-25): the surface rule (grass, a tree, a snow layer, a lake, a bridge over water, a floating island, a 2-block ledge over 7 blocks of air not over the ground); true columns laid into every tile that has them as a corner (ring too) or a cell's middle, at every tier; the shared edges the same bits after; a worse source (L1) not over L0",
        "QUEUE": "FAR-MESH throughput (11-24): asked tiles worked out best first by where the camera is going, in tile sizes; left behind or not asked again for 10 s taken off; the allowance spent when taken; at most 4096, the worst ranked dropped; a tier's reach not shrunk by stand-ins asked near",
        "GROUPS": "DH-B2-P1/P2: a group is made when full or 1 s on, at once when smaller; taken away (and kept away) where chunks are loaded; costs; cells of 1024 blocks across tiers; at most 64 groups (52 headings)",
        "TIERKEY": "DH-B2-P2: keys with a tier there and back (negative too); parent of each child; tile middles and distance to a tile of each tier",
        "TIERS": "DH-B2-P2: four tiers, 52 headings: no tile twice, none inside another, every place of the far lane covered exactly once, the finest lane all finest, beyond the third lane all coarsest; nearest (finest) first",
        "MERGE": "DH-B2-P2: merged boxes: every cell with ground in exactly one box at its own top, bottom the lowest of its cells, one kind a box; fewer boxes than cells; rounding steps",
        "BOXES": "DH-B2-P2: default lanes, 52 headings, sea / plain / mountains: at most 27 000 boxes after merging, the finest tier along rows only (the same as before P2)",
        "ONETIER": "DH-B2-P2: with the finest lane empty and the coarser no bigger, every tile the one-tier lane had is still had at the 128 tier",
        "TRUTHCACHE": "FAR-MESH truth kept (Fable 11-24): merged a sample at a time (part truth, part rules), never going back to the rules; bounded, the farthest first; at most 8 tiles a second sent again, each once while waiting; forgotten on a restart",
        "FINE": "FM2-1b adaptive cells' tile data (11-25): flags as DhGroundSplit's, written and read back the same (a far sample escaped); two tiles side by side agree on their shared edge's middles, had or not and their values; the server's level down at once when busy (0 over 80% or 45 ms, 1 over 60%), up only after 10 calm seconds",
        "SPLIT": "FM2-1b adaptive cells (11-25, prototype): every template (split with its sub-cells' fans, 16 edge masks, v7 two or four) covers its cell exactly once, counter-clockwise, with no vertex inside another triangle's edge; 1e5 random shared cell edges carry the same vertices from both sides (no T-vertex), edge middles present on some and not all; a tile's ring flags the neighbouring tile's own (a border drawn before the neighbour comes the same as after)",
        "TRUTHDISK": "FM2-1b (11-25): true columns on disk: not had (and not taken) until their region is loaded off the caller's thread; back the same after close and reopen (no water kept as none; negative places; tier 0's middles); off the sample lattice not kept; another stamp not read and its file deleted; no .tmp left",
        "DISKCACHE": "FAR-MESH disk cache D (Fable 11-24): a tile back the same after close and reopen, coloured or not apart; another stamp or a bad file not read and deleted (Fable 11-24); over the cap the least lately used file goes; no .tmp left",
        "VOID": "a cell without ground is known as such; the one next to it is not drawn down to the world's floor for it; a tile with none at all is empty",
    }
    for k, text in names.items():
        check(v.get(k), text)
    if all(v.values()) and not args.baseline_only:
        from dh_ground_mutation_validation import validate_output, target_rows
        focusable = {"TRUTH", "TRUTHDISK", "SPLIT", "FINE", "COVERFAST"}
        focus_baselines = {}
        for what, old, new, name, line in selected:
            if sources[name].count(old) != 1:
                check(False, f"mutation '{what}': its place in the source was not found exactly once")
                continue
            focus = line if args.focused and line in focusable else None
            if focus and focus not in focus_baselines:
                control = run(sources, focus)
                problem = validate_output(out, control, target_rows(line))
                try:
                    valid = problem is None and verdicts(control, line).get(line) is True
                except (TypeError, ValueError, OverflowError):
                    valid = False
                focus_baselines[focus] = valid
                if not valid:
                    print(f"FOCUS FALLBACK {focus}: {problem or 'baseline assertion failed'}", flush=True)
            if focus and not focus_baselines[focus]:
                focus = None
            m = run({**sources, name: sources[name].replace(old, new)}, focus)
            if m is None or m.startswith("COMPILE") or "\nRUN " in m:
                # An invalid mutant is not evidence that its intended assertion
                # detected the bug. Report separately rather than false PASS.
                check(False, f"mutation '{what}': compiler/runtime failure, not a verified behavioural kill: {str(m)[-500:]}")
                continue
            problem = validate_output(out, m, target_rows(line))
            if problem:
                check(False, f"mutation '{what}': unverified output: {problem}")
                continue
            try:
                detected = verdicts(m, line).get(line) is False
            except (TypeError, ValueError, OverflowError) as exc:
                check(False, f"mutation '{what}': malformed probe output: {exc}")
                continue
            check(detected, f"mutation '{what}' goes unnoticed by {line}")
            if detected:
                print(f"KILLED {name}/{line}: {what}", flush=True)

print(("PASS" if FAIL == 0 else "FAIL"), "dh_ground", PASS, "passed,", FAIL, "failed")
sys.exit(1 if FAIL else 0)

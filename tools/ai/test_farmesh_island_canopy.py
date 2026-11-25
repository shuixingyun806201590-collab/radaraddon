#!/usr/bin/env python3
"""Island-canopy data path: compile the actual dependency-free repository sources with Java 17+."""
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java"
PKG = SRC / "com/yourname/radaraddon/dhground"
JAVA = r'''
package com.yourname.radaraddon.dhground.client;
import com.yourname.radaraddon.dhground.*;
import java.util.*;
public final class IslandCanopyProbe {
    static final int X = DhGroundSurfaceRule.NO_WATER;
    static int count;
    static void check(boolean v, String msg) {
        if (!v) throw new AssertionError(msg);
        count++; System.out.println("PASS " + msg);
    }
    static DhGroundTile tile(int t,int x,int z) {
        short[] h=new short[DhGroundTile.LATTICE*DhGroundTile.LATTICE],
                c=new short[DhGroundTile.CORNERS*DhGroundTile.CORNERS];
        Arrays.fill(h,(short)70); Arrays.fill(c,(short)70);
        return new DhGroundTile(t,x,z,(short)63,(short)-64,h,new short[DhGroundTile.N*DhGroundTile.N],null,null,null,c);
    }
    static int k(int i,int j) { return (i+1)*DhGroundTile.CORNERS+j+1; }
    public static void main(String[] args) {
        int A=DhGroundSurfaceRule.AIR,L=DhGroundSurfaceRule.LEAVES,G=DhGroundSurfaceRule.LOG,S=DhGroundSurfaceRule.SOLID,W=DhGroundSurfaceRule.LIQUID;
        int[] bot={91,85,71,-64}, top={319,90,84,70}, kinds={A,L,G,S};
        int[] crown=DhGroundSurfaceRule.surfaceWithCanopy(bot,top,kinds,4);
        check(crown[0]==70 && crown[1]==X && crown[3]==90,"real leaf top remains independent of bare ground");
        check(Arrays.equals(Arrays.copyOf(crown,3),DhGroundSurfaceRule.surface(bot,top,kinds,4)),"legacy surface unchanged");
        check(DhGroundSurfaceRule.surfaceWithCanopy(new int[]{71,-64},new int[]{90,70},new int[]{G,S},2)[3]==X,"bare log is not a canopy");
        check(DhGroundSurfaceRule.surfaceWithCanopy(new int[]{71,-64},new int[]{90,70},new int[]{A,S},2)[3]==X,"treeless ground stays treeless");
        check(DhGroundSurfaceRule.surfaceWithCanopy(new int[]{80,64,-64},new int[]{90,79,63},new int[]{L,W,S},3)[3]==X,"wet column rejected");
        check(DhGroundSurfaceRule.surfaceWithCanopy(new int[]{140,71,-64},new int[]{150,139,70},new int[]{L,A,S},3)[3]==X,"implausibly high floating foliage rejected");
        int[][] runs=DhGroundL1.runs(new int[]{-64,71,85},new int[]{71,85,91},new int[]{S,G,L},3);
        int[] decoded=DhGroundSurfaceRule.surfaceWithCanopy(runs[0],runs[1],runs[2],runs[2].length);
        check(decoded[3]==90 && decoded[0]==70,"DH exclusive top decoded correctly");
        Map<Long,DhGroundTile> m=new HashMap<>();
        DhGroundTile a=tile(0,0,0), b=tile(0,1,0), c=tile(1,0,0);
        m.put(a.key(),a);m.put(b.key(),b);m.put(c.key(),c);
        DhGroundTruthApply.Column col=DhGroundL1.column(64,0,decoded);
        check(col.canopy()==90,"L1 column carries canopy");
        m.putAll(DhGroundTruthApply.apply(List.of(col),m::get,1));
        check(m.get(a.key()).cornerCanopy[k(8,0)]==90 && m.get(b.key()).cornerCanopy[k(0,0)]==90 && m.get(c.key()).cornerCanopy[k(4,0)]==90,"shared corner identical across tiles and tiers");
        check(m.get(a.key()).corner(8,0)==70 && a.cornerCanopy==null,"ground unchanged and old tile immutable");
        DhGroundTile old=m.get(a.key());
        m.putAll(DhGroundTruthApply.apply(List.of(new DhGroundTruthApply.Column(64,0,70,X,DhGroundTruthApply.L1,94)),m::get,1));
        check(!DhGroundMeshTruthLay.same(old,m.get(a.key())) && m.get(a.key()).cornerCanopy[k(8,0)]==94,"canopy-only update is retained");
        old=m.get(a.key());
        m.putAll(DhGroundTruthApply.apply(List.of(new DhGroundTruthApply.Column(64,0,70,X,DhGroundTruthApply.L0)),m::get,1));
        check(!DhGroundMeshTruthLay.same(old,m.get(a.key())) && m.get(a.key()).cornerCanopy[k(8,0)]==DhGroundTile.NONE,"L0 clears stale crown even with same ground");
        m.putAll(DhGroundTruthApply.apply(List.of(col),m::get,1));
        check(m.get(a.key()).cornerFrom[k(8,0)]==DhGroundTruthApply.L0 && m.get(a.key()).corner(8,0)==70 && m.get(a.key()).cornerCanopy[k(8,0)]==90,"L1 can attach matched evidence without replacing L0 ground");
        m.putAll(DhGroundTruthApply.apply(List.of(new DhGroundTruthApply.Column(64,0,70,X,DhGroundTruthApply.L0,DhGroundTruthApply.CROWN_PRESENT_UNKNOWN)),m::get,1));
        check(m.get(a.key()).cornerCanopy[k(8,0)]==90,"L0 foliage flag preserves matched crown");
        m.putAll(DhGroundTruthApply.apply(List.of(new DhGroundTruthApply.Column(64,0,70,X,DhGroundTruthApply.L0,X)),m::get,1));
        m.putAll(DhGroundTruthApply.apply(List.of(col),m::get,1));
        check(m.get(a.key()).cornerCanopy[k(8,0)]==DhGroundTile.NO_CROWN,"confirmed treeless L0 vetoes stale DH foliage");
        old=m.get(a.key());
        m.putAll(DhGroundTruthApply.apply(List.of(new DhGroundTruthApply.Column(64,0,70,75,DhGroundTruthApply.L0)),m::get,1));
        check(!DhGroundMeshTruthLay.same(old,m.get(a.key())) && m.get(a.key()).cornerWater[k(8,0)]==75,"water-only correction retained");
        m.putAll(DhGroundTruthApply.apply(List.of(new DhGroundTruthApply.Column(4,4,70,X,DhGroundTruthApply.L1,90)),m::get,1));
        check(m.get(a.key()).heightCanopy[DhGroundTile.at(0,0)]==90,"cell middle carries canopy");
        DhGroundTile f=m.get(a.key());
        check(DhGroundCanopy.middle(f,0,0)==20 && DhGroundCanopy.at(f,0.5,0.5)==20,"center-only crown is not lost on flat ground");
        check(DhGroundCanopy.at(f,0,0)==0,"unknown crown is not invented at a corner");
        check(DhGroundCanopy.coverage(f,0.5,0.5)==1 && DhGroundCanopy.coverage(f,0,0)==0,"known versus unknown evidence separated");
        Map<Long,DhGroundTile> g=new HashMap<>();
        DhGroundTile fine=tile(0,0,0), right=tile(0,1,0), coarse=tile(1,0,0);
        for(DhGroundTile v:List.of(fine,right,coarse))g.put(v.key(),v);
        List<DhGroundTruthApply.Column> forest=new ArrayList<>();
        for(int x=0;x<=128;x+=4) for(int z=0;z<=128;z+=4)
            forest.add(new DhGroundTruthApply.Column(x,z,70,X,DhGroundTruthApply.L1,92));
        g.putAll(DhGroundTruthApply.apply(forest,g::get,1));
        fine=g.get(fine.key());right=g.get(right.key());coarse=g.get(coarse.key());
        check(DhGroundCanopy.actual(fine) && DhGroundCanopy.at(fine,2.25,3.75)==22,"constant forest height preserved across triangles");
        for(int j=0;j<=32;j++) {
            double z=j/4.0;
            check(DhGroundCanopy.at(fine,8,z)==DhGroundCanopy.at(right,0,z),"shared crown edge "+j);
        }
        DhGroundMeshBand band=new DhGroundMeshBand(0,64,0,64,16,Map.of(coarse.key(),coarse),false,false);
        DhGroundTile unknown=tile(0,0,0);
        check(DhGroundCanopy.blended(unknown,band,2,2,0)==22,"unknown fine evidence inherits measured coarse crown");
        DhGroundTile noTree=DhGroundTruthApply.apply(List.of(new DhGroundTruthApply.Column(16,16,70,X,DhGroundTruthApply.L1,X)),k->k==unknown.key()?unknown:null,0).get(unknown.key());
        check(DhGroundCanopy.blended(noTree,band,2,2,0)==0,"confirmed no-crown does not inherit forest");
        check(DhGroundCanopy.blended(noTree,band,2,2,1)==22,"coarse field authoritative at full band weight");
        DhGroundMeshBand missingBand=new DhGroundMeshBand(0,64,0,64,16,Map.of(),false,false);
        check(DhGroundCanopy.blended(fine,missingBand,2,2,1)==22,"missing coarse tile does not erase measured fine crown");
        check(DhGroundCanopy.encode(0)==0 && DhGroundCanopy.encode(64)==255 && DhGroundCanopy.encode(22)==88,"quarter-block encoding fits unsigned byte");
        check(DhGroundCanopy.markedDelta(-99999)==12000 && DhGroundCanopy.markedDelta(99999)==28000,"crown marker is disjoint from bare signed-short delta");
        check(DhGroundCanopy.markedDelta(3.25)-DhGroundCanopy.MARKER==13,"bare morph delta remains exact");
        check(DhGroundCanopy.at(fine,-1,0)==0,"outside tile lookup rejected");
        check(!DhGroundCanopy.actual(noTree),"known treeless tile avoids overlay work");
        // Sparse centers/corners of a dense stand: missing is not a zero-height hole.
        DhGroundTile sparse=tile(0,0,0);
        List<DhGroundTruthApply.Column> patch=List.of(
            new DhGroundTruthApply.Column(12,12,70,X,DhGroundTruthApply.L1,90),
            new DhGroundTruthApply.Column(20,12,70,X,DhGroundTruthApply.L1,90),
            new DhGroundTruthApply.Column(12,20,70,X,DhGroundTruthApply.L1,90),
            new DhGroundTruthApply.Column(20,20,70,X,DhGroundTruthApply.L1,90));
        final DhGroundTile seed=sparse;
        sparse=DhGroundTruthApply.apply(patch,k->k==seed.key()?seed:null,0).get(seed.key());
        check(DhGroundCanopy.at(sparse,2,2)==20,"four measured crowns reconstruct missing interior corner");
        check(DhGroundCanopy.at(sparse,2,1.5)>15,"sparse dense stand stays continuous");
        final DhGroundTile once=sparse;
        check(DhGroundTruthApply.apply(patch,k->k==once.key()?once:null,0).isEmpty(),"identical foliage batch does not rebuild tile");
        DhGroundTile cleared=DhGroundTruthApply.apply(List.of(new DhGroundTruthApply.Column(16,16,70,X,DhGroundTruthApply.L1,X)),k->k==once.key()?once:null,0).get(once.key());
        check(DhGroundCanopy.at(cleared,2,2)==0,"measured clearing is not filled by neighbors");
        DhGroundTile wet=DhGroundTruthApply.apply(List.of(new DhGroundTruthApply.Column(16,16,70,75,DhGroundTruthApply.L1,90)),k->k==once.key()?once:null,0).get(once.key());
        check(DhGroundCanopy.at(wet,2,2)==0,"explicit water vetoes reconstruction");
        Map<Long,DhGroundTile> seam=new HashMap<>();
        DhGroundTile left=tile(0,0,0), rr=tile(0,1,0);
        seam.put(left.key(),left); seam.put(rr.key(),rr);
        List<DhGroundTruthApply.Column> edge=List.of(
            new DhGroundTruthApply.Column(60,12,70,X,DhGroundTruthApply.L1,90),
            new DhGroundTruthApply.Column(68,12,70,X,DhGroundTruthApply.L1,94),
            new DhGroundTruthApply.Column(60,20,70,X,DhGroundTruthApply.L1,90),
            new DhGroundTruthApply.Column(68,20,70,X,DhGroundTruthApply.L1,94));
        seam.putAll(DhGroundTruthApply.apply(edge,seam::get,0));
        check(DhGroundCanopy.at(seam.get(left.key()),8,2)==22,"reconstructed boundary uses both sides");
        for(int j=0;j<=32;j++) check(DhGroundCanopy.at(seam.get(left.key()),8,j/4.0)==DhGroundCanopy.at(seam.get(rr.key()),0,j/4.0),"sparse halo edge "+j);
        check(DhGroundCanopy.blended(sparse,band,2,2,0)==22,"coarse fallback does not add two canopy heights");
        double[] flatRoof={20,20,20,20,20}, oldRoof={16,16,16,16,16};
        check(DhGroundCanopy.diagonal(flatRoof,oldRoof),"flat roof can use two triangles");
        oldRoof[4]=16.25;
        check(!DhGroundCanopy.diagonal(flatRoof,oldRoof),"old shape prevents unsafe topology collapse");
        check(!DhGroundCanopy.visibleTriangle(new double[]{.1,.1,.1},new double[]{.1,.1,.1},0,1,2),"subquantum triangle omitted");
        check(DhGroundCanopy.visibleTriangle(new double[]{0,0,0},new double[]{0,.25,0},0,1,2),"fading old triangle retained");
        final DhGroundTile midSeed=tile(0,0,0);
        DhGroundTile midL0=DhGroundTruthApply.apply(List.of(new DhGroundTruthApply.Column(4,4,70,X,DhGroundTruthApply.L0,DhGroundTruthApply.CROWN_PRESENT_UNKNOWN)),k->k==midSeed.key()?midSeed:null,0).get(midSeed.key());
        DhGroundTile midL1=DhGroundTruthApply.apply(List.of(new DhGroundTruthApply.Column(4,4,70,X,DhGroundTruthApply.L1,90)),k->k==midL0.key()?midL0:null,0).get(midL0.key());
        check(midL1.heightFrom[DhGroundTile.at(0,0)]==DhGroundTruthApply.L0 && DhGroundCanopy.middle(midL1,0,0)==20,"L1 supplements matching L0 center");
        DhGroundTile midWet=DhGroundTruthApply.apply(List.of(new DhGroundTruthApply.Column(4,4,70,75,DhGroundTruthApply.L0)),k->k==midL1.key()?midL1:null,0).get(midL1.key());
        check(DhGroundTruthApply.apply(List.of(new DhGroundTruthApply.Column(4,4,70,X,DhGroundTruthApply.L1,90)),k->k==midWet.key()?midWet:null,0).isEmpty(),"wet L0 center vetoes stale L1");
        int[] profile=DhGroundSurfaceRule.surfaceWithCanopyProfile(new int[]{90,85,71,-64},new int[]{92,87,84,70},new int[]{L,L,G,S},4);
        check(profile[3]==92 && profile[4]==85 && profile[5]==6,"separated leaf runs preserve gaps and thickness");
        int[] overlapping=DhGroundSurfaceRule.surfaceWithCanopyProfile(new int[]{85,83,-64},new int[]{90,87,70},new int[]{L,L,S},3);
        check(overlapping[3]==90 && overlapping[4]==83 && overlapping[5]==8,"overlapping runs counted once");
        int[] tall=DhGroundSurfaceRule.surfaceWithCanopyProfile(new int[]{71,-64},new int[]{134,70},new int[]{L,S},2);
        check(tall[3]==134 && tall[4]==71 && tall[5]==64,"full 64 block mask");
        check(Arrays.equals(Arrays.copyOf(profile,4),DhGroundSurfaceRule.surfaceWithCanopy(new int[]{90,85,71,-64},new int[]{92,87,84,70},new int[]{L,L,G,S},4)),"legacy four fields remain equal");
        int[] wetProfile=DhGroundSurfaceRule.surfaceWithCanopyProfile(new int[]{80,64,-64},new int[]{90,79,63},new int[]{L,W,S},3);
        check(wetProfile[3]==X && wetProfile[4]==X && wetProfile[5]==0,"wet profile has no foliage");
        DhGroundTile sameCrownBase=midL1;
        DhGroundTile changedCrown=DhGroundTruthApply.apply(List.of(new DhGroundTruthApply.Column(4,4,70,X,DhGroundTruthApply.L1,92)),k->k==sameCrownBase.key()?sameCrownBase:null,0).get(sameCrownBase.key());
        check(!DhGroundCanopy.needsRelight(sameCrownBase,changedCrown),"crown-only update does not require intermediate CPU light steps");
        DhGroundTile changedGround=DhGroundTruthApply.apply(List.of(new DhGroundTruthApply.Column(4,4,71,X,DhGroundTruthApply.L0)),k->k==sameCrownBase.key()?sameCrownBase:null,0).get(sameCrownBase.key());
        check(DhGroundCanopy.needsRelight(sameCrownBase,changedGround),"changed ground retains light steps");
        short pp=DhGroundTruthApply.packCrownProfile(70,92,85,6);
        check(DhGroundTruthApply.crownBottom(pp)==15 && DhGroundTruthApply.crownOccupied(pp)==6,"profile encoding round trip");
        check(DhGroundTruthApply.packCrownProfile(70,92,85,9)==0,"impossible occupancy rejected");
        final DhGroundTile profileSeed=tile(0,0,0);
        DhGroundTile profiled=DhGroundTruthApply.apply(List.of(DhGroundL1.column(4,4,profile)),k->k==profileSeed.key()?profileSeed:null,0).get(profileSeed.key());
        int mk=DhGroundTile.at(0,0);
        check(profiled.heightCrownProfile[mk]==pp && profiled.heightCanopy[mk]==92,"DH profile stored in immutable tile");
        check(profiled.withFine(null).heightCrownProfile==profiled.heightCrownProfile,"fine snapshot preserves profile");
        DhGroundTile profileL0=DhGroundTruthApply.apply(List.of(new DhGroundTruthApply.Column(4,4,70,X,DhGroundTruthApply.L0,DhGroundTruthApply.CROWN_PRESENT_UNKNOWN)),k->k==profiled.key()?profiled:null,0).get(profiled.key());
        check(profileL0.heightCrownProfile[mk]==pp,"matched L0 foliage keeps measured profile");
        DhGroundTile profileClear=DhGroundTruthApply.apply(List.of(new DhGroundTruthApply.Column(4,4,70,X,DhGroundTruthApply.L0,X)),k->k==profileL0.key()?profileL0:null,0).get(profileL0.key());
        check(profileClear.heightCrownProfile[mk]==0 && profileClear.heightCanopy[mk]==DhGroundTile.NO_CROWN,"clear L0 removes measured profile");
        check(DhGroundTruthApply.apply(List.of(DhGroundL1.column(4,4,profile)),k->k==profiled.key()?profiled:null,0).isEmpty(),"duplicate profile is a no-op");
        System.out.println("PASS total "+count);
    }
}
'''
def main():
    with tempfile.TemporaryDirectory() as d:
        d = Path(d)
        test = d / "IslandCanopyProbe.java"
        test.write_text(JAVA, encoding="utf-8")
        sources = [PKG / p for p in ("DhGroundSurfaceRule.java", "DhGroundTile.java", "DhGroundTruthApply.java", "client/DhGroundL1.java", "client/DhGroundMeshTruthLay.java", "client/DhGroundCanopy.java")]
        subprocess.run(["javac", "-encoding", "UTF-8", "-proc:none", "-sourcepath", str(SRC), "-d", str(d)] + [str(p) for p in sources] + [str(test)], check=True)
        subprocess.run(["java", "-cp", str(d), "com.yourname.radaraddon.dhground.client.IslandCanopyProbe"], check=True)
if __name__ == "__main__":
    main()

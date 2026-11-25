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
        check(m.get(a.key()).cornerFrom[k(8,0)]==DhGroundTruthApply.L0 && m.get(a.key()).cornerCanopy[k(8,0)]==DhGroundTile.NONE,"L1 cannot replace L0");
        old=m.get(a.key());
        m.putAll(DhGroundTruthApply.apply(List.of(new DhGroundTruthApply.Column(64,0,70,75,DhGroundTruthApply.L0)),m::get,1));
        check(!DhGroundMeshTruthLay.same(old,m.get(a.key())) && m.get(a.key()).cornerWater[k(8,0)]==75,"water-only correction retained");
        m.putAll(DhGroundTruthApply.apply(List.of(new DhGroundTruthApply.Column(4,4,70,X,DhGroundTruthApply.L1,90)),m::get,1));
        check(m.get(a.key()).heightCanopy[DhGroundTile.at(0,0)]==90,"cell middle carries canopy");
        System.out.println("PASS total "+count);
    }
}
'''
def main():
    with tempfile.TemporaryDirectory() as d:
        d = Path(d)
        test = d / "IslandCanopyProbe.java"
        test.write_text(JAVA, encoding="utf-8")
        sources = [PKG / p for p in ("DhGroundSurfaceRule.java", "DhGroundTile.java", "DhGroundTruthApply.java", "client/DhGroundL1.java", "client/DhGroundMeshTruthLay.java")]
        subprocess.run(["javac", "-encoding", "UTF-8", "-proc:none", "-sourcepath", str(SRC), "-d", str(d)] + [str(p) for p in sources] + [str(test)], check=True)
        subprocess.run(["java", "-cp", str(d), "com.yourname.radaraddon.dhground.client.IslandCanopyProbe"], check=True)
if __name__ == "__main__":
    main()

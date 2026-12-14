package com.yourname.radaraddon.ai.ground.nav;
public class NodeGrowth {
    public static void main(String[] args) {
        GroundNavNodes nodes=new GroundNavNodes(4);
        for (int round=0; round<3; round++) {
            nodes.clear();
            for (int i=0; i<60000; i++) {
                long k=GroundNavMath.chunkKey(i,-i);
                int q=nodes.probe(k);
                if (q>=0 || nodes.insert(k,i,-i,q)!=i) throw new AssertionError(i);
            }
            for (int i=59999; i>=0; i--) {
                long k=GroundNavMath.chunkKey(i,-i);
                if(nodes.get(k,i,-i)!=i || nodes.probe(k)!=i || nodes.a[i]!=i || nodes.b[i]!=-i) throw new AssertionError(i);
            }
        }
        System.out.println("PASS 180000 insert and reverse lookup cycles");
    }
}

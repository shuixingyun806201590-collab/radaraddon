package com.yourname.radaraddon.dhground;

import java.nio.file.Files;
import java.util.Arrays;

public final class TruthDiskRecoveryCheck {
    private static void expect(DhGroundTruthDisk d,int x,int z,int ground,int water,int flags) throws Exception {
        int[] expected={ground,water,flags};
        int[] a=d.get(x,z);
        if(a==null) { d.settle(); a=d.get(x,z); }
        if(!Arrays.equals(a,expected)) throw new AssertionError("disk round trip "+x+","+z+": "+Arrays.toString(a));
    }
    private static void put(DhGroundTruthDisk d,int x,int z,int ground,int water,int flags) throws Exception {
        if(!d.put(x,z,ground,water,flags)) {
            d.settle();
            if(!d.put(x,z,ground,water,flags)) throw new AssertionError("retry");
        }
    }
    public static void main(String[] args) throws Exception {
        var dir=Files.createTempDirectory("farmesh-truth-check");
        try {
            int dry=DhGroundSurfaceRule.NO_WATER;
            var d=new DhGroundTruthDisk(dir,123,Long.MAX_VALUE,System.err::println);
            try {
                for(int i=0;i<260;i++) put(d,(i-130)*512,0,i,dry,i&127);
                // Revisit an evicted region, then overwrite a live region before the final barrier.
                expect(d,-130*512,0,0,dry,0);
                put(d,-130*512,0,999,70,5);
                put(d,4,4,42,43,127);
            } finally { d.close(); }
            d.close();
            if(d.get(4,4)!=null || d.put(4,4,1,2,3)) throw new AssertionError("closed store accepted work");
            var reopened=new DhGroundTruthDisk(dir,123,Long.MAX_VALUE,System.err::println);
            try {
                expect(reopened,-130*512,0,999,70,5);
                expect(reopened,129*512,0,259,dry,259&127);
                expect(reopened,4,4,42,43,127);
            } finally { reopened.close(); }
            var stale=new DhGroundTruthDisk(dir,124,Long.MAX_VALUE,System.err::println);
            try {
                stale.get(4,4); stale.settle();
                if(stale.get(4,4)!=null) throw new AssertionError("stale world stamp");
            } finally { stale.close(); }
            System.out.println("TruthDiskRecoveryCheck PASS");
        } finally {
            try(var files=Files.walk(dir)) {
                for(var p:files.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
            }
        }
    }
}

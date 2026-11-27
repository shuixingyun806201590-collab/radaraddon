package com.yourname.radaraddon.dhground;

import java.util.LinkedHashSet;
import java.util.Random;

public final class SentHistoryCheck {
    public static void main(String[] args) {
        long cases=0;
        Random r=new Random(1402);
        for(int limit:new int[]{1,2,7,16,31,128,4096}) {
            DhGroundSentHistory h=new DhGroundSentHistory(limit);
            LinkedHashSet<Long> ref=new LinkedHashSet<>();
            for(int i=0;i<12000;i++) {
                long k=i%11==0?Long.MIN_VALUE:i%13==0?Long.MAX_VALUE:r.nextInt(limit*3);
                ref.remove(k); ref.add(k);
                if(ref.size()>limit) { var it=ref.iterator(); it.next(); it.remove(); }
                h.sent(k);
                long[] a=h.snapshot();
                if(h.size()!=ref.size() || a!=h.snapshot() || a.length>limit) throw new AssertionError("size/cache");
                int j=0;
                for(long value:ref) if(a[j++]!=value) throw new AssertionError("order");
                cases++;
            }
        }
        System.out.println(cases+" histories PASS");
    }
}

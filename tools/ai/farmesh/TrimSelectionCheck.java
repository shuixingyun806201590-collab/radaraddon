package com.yourname.radaraddon.dhground;
import java.util.*;
import java.util.concurrent.*;
public final class TrimSelectionCheck {
    public static void main(String[] args) {
        Random random=new Random(8132026L);
        int cases=0; long samples=0;
        for(int n:new int[]{0,1,7,32,256,1024,8192,16384})
            for(int limit:new int[]{-1,0,1,7,128,1024,20000})
                for(int mode=0;mode<6;mode++) {
                    var selector=new DhGroundTrimSelection<Object>(limit);
                    var reference=new ArrayList<DhGroundTrimSelection.Candidate<Object>>();
                    for(int i=0;i<n;i++) {
                        double d=switch(mode){case 0->random.nextInt(12);case 1->i;case 2->-i;case 3->0;case 4->random.nextDouble()*1e5;default->switch(i%5){case 0->Double.NaN;case 1->Double.POSITIVE_INFINITY;case 2->-0.0;case 3->0.0;default->Double.NEGATIVE_INFINITY;};};
                        Object token=new Object(); long key=random.nextLong();
                        selector.offer(d,key,token);
                        reference.add(new DhGroundTrimSelection.Candidate<>(d,i,key,token));
                    }
                    reference.sort(Comparator.comparingDouble((DhGroundTrimSelection.Candidate<Object> x)->x.distance()).reversed());
                    var expected=reference.subList(0,Math.min(n,Math.max(0,limit)));
                    if(!expected.equals(selector.selected())||!expected.equals(selector.selected()))throw new AssertionError(n+"/"+limit+"/"+mode);
                    cases++; samples+=n;
                }
        var map=new ConcurrentHashMap<Long,CompletableFuture<Integer>>();
        var old=CompletableFuture.completedFuture(1); var replacement=new CompletableFuture<Integer>();
        map.put(1L,old); var select=new DhGroundTrimSelection<CompletableFuture<Integer>>(1);select.offer(1,1L,old);map.put(1L,replacement);
        var candidate=select.selected().get(0);
        if(map.remove(candidate.key(),candidate.value())||map.get(1L)!=replacement)throw new AssertionError("replacement removed");
        System.out.printf("%d selection cases, %d candidates, replacement identity check PASS%n",cases,samples);
    }
}

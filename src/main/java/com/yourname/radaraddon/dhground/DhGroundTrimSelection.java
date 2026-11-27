package com.yourname.radaraddon.dhground;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;

/** Bounded farthest-first selection; ties preserve the input iteration order. */
final class DhGroundTrimSelection<T> {
    record Candidate<T>(double distance, long order, long key, T value) {}
    private final int limit;
    private long order;
    private final Comparator<Candidate<T>> worstFirst = (a,b) -> {
        int c=Double.compare(a.distance(), b.distance());
        return c!=0 ? c : Long.compare(b.order(), a.order());
    };
    private final PriorityQueue<Candidate<T>> heap;
    DhGroundTrimSelection(int limit) {
        this.limit=Math.max(0,limit);
        heap=new PriorityQueue<>(Math.max(1,this.limit),worstFirst);
    }
    void offer(double distance,long key,T value) {
        long seq=order++;
        if(limit==0) return;
        if(heap.size()==limit) {
            // Later equal-distance entries never displace earlier ones.
            if(Double.compare(distance,heap.peek().distance())<=0) return;
            heap.poll();
        }
        heap.add(new Candidate<>(distance,seq,key,value));
    }
    List<Candidate<T>> selected() {
        List<Candidate<T>> result=new ArrayList<>(heap);
        result.sort(worstFirst.reversed());
        return result;
    }
}

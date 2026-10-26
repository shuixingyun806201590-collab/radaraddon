package com.yourname.radaraddon.gps;

import java.util.LinkedHashMap;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.locks.LockSupport;

/** One low-priority worker. Between small batches it yields; no live world is reachable here. */
final class GpsSeedWorker implements Runnable {
    private final BlockingQueue<GpsSeedWork> jobs;
    private final BlockingQueue<GpsSeedResult> results;
    private final LinkedHashMap<GpsSeedEpoch,GpsSeedSampler> samplers=new LinkedHashMap<>(8,.75f,true);
    GpsSeedWorker(BlockingQueue<GpsSeedWork> jobs,BlockingQueue<GpsSeedResult> results){this.jobs=jobs;this.results=results;}
    @Override public void run(){
        while(!Thread.currentThread().isInterrupted()){
            try{GpsSeedWork work=jobs.take();results.put(sample(work));}
            catch(InterruptedException stop){Thread.currentThread().interrupt();return;}
        }
    }
    GpsSeedResult sample(GpsSeedWork work){
        GpsSeedEpoch epoch=work.epoch();GpsMapTileKey tile=work.key().tile();
        if(!epoch.active||!work.active().get()||epoch.blueprint==null)return failed(work);
        try{
            samplers.keySet().removeIf(e->!e.active);
            GpsSeedSampler sampler=samplers.computeIfAbsent(epoch,e->new GpsSeedSampler(e.blueprint));
            while(samplers.size()>8)samplers.remove(samplers.keySet().iterator().next());
            int[] colors=new int[GpsMapRules.SAMPLES];short[] heights=new short[colors.length];
            for(int i=0;i<colors.length;i++){
                if(!epoch.active||!work.active().get()||Thread.currentThread().isInterrupted())return failed(work);
                GpsMapSample sample=sampler.sample(tile.x()+(i%8)*tile.step(),tile.z()+(i/8)*tile.step(),tile.step());
                colors[i]=sample.argb();heights[i]=(short)sample.y();
                if((i&7)==7)LockSupport.parkNanos(2_000_000); // Bounded work batches, independent from server tick.
            }
            if(!epoch.active||!work.active().get())return failed(work);
            return new GpsSeedResult(work,GpsMapRules.OK,colors,heights,"");
        }catch(RuntimeException|LinkageError failure){return new GpsSeedResult(work,GpsMapRules.FAILED,new int[0],new short[0],failure.getClass().getSimpleName());}
    }
    private static GpsSeedResult failed(GpsSeedWork work){return new GpsSeedResult(work,GpsMapRules.FAILED,new int[0],new short[0],"cancelled");}
}

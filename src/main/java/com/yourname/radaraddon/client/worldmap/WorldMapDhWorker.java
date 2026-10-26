package com.yourname.radaraddon.client.worldmap;

import java.util.*;

/** One bounded worker owns both DH reads and its pooled soft-cache lifecycle. Never waits on the game thread. */
public final class WorldMapDhWorker implements AutoCloseable {
    public static final int CAPACITY=8,MAX_POINTS=4096;
    private final Object lock=new Object();
    private final LinkedHashMap<WorldMapDhKey,WorldMapDhJob> pending=new LinkedHashMap<>();
    private final LinkedHashMap<WorldMapDhKey,WorldMapDhResult> ready=new LinkedHashMap<>();
    private final ArrayDeque<WorldMapDhJob> jobs=new ArrayDeque<>();
    private final Thread worker;private final long timeoutNanos;
    private long epoch=Long.MIN_VALUE;private boolean closed;private WorldMapDhJob running;
    // These cache fields are accessed only by the one worker. invalidate() never clears a pooled DH source.
    private long cacheEpoch=Long.MIN_VALUE;private Object cache,cacheWrapper;private WorldMapDhSource cacheSource;
    private volatile String failure="";
    public WorldMapDhWorker(){this(10_000_000_000L);}
    WorldMapDhWorker(long timeoutNanos){this.timeoutNanos=Math.max(1,timeoutNanos);worker=new Thread(this::run,"radaraddon-gps-dh");worker.setDaemon(true);worker.setPriority(Thread.MIN_PRIORITY);worker.start();}
    public boolean submit(long token,Object wrapper,int x,int z,WorldMapDhSource source){
        if(wrapper==null||source==null)return false;
        synchronized(lock){
            if(closed)return false;if(epoch==Long.MIN_VALUE)epoch=token;if(token!=epoch)return false;expire(System.nanoTime());
            WorldMapDhKey key=new WorldMapDhKey(token,wrapper,x,z);if(pending.containsKey(key))return true;
            // Abandoned ready results must not permanently fill the queue after panning to another map area.
            while(occupied()>=CAPACITY&&!ready.isEmpty()){WorldMapDhKey old=ready.keySet().iterator().next();ready.remove(old);pending.remove(old);}
            if(occupied()>=CAPACITY)return false;
            WorldMapDhJob job=new WorldMapDhJob(key,source,System.nanoTime());pending.put(key,job);jobs.addLast(job);lock.notifyAll();return true;
        }
    }
    public WorldMapDhResult poll(long token,Object wrapper,int x,int z){
        synchronized(lock){if(closed||token!=epoch)return null;expire(System.nanoTime());WorldMapDhKey key=new WorldMapDhKey(token,wrapper,x,z);WorldMapDhResult result=ready.remove(key);if(result!=null)pending.remove(key);return result;}
    }
    public void invalidate(long nextEpoch){
        synchronized(lock){epoch=nextEpoch;for(WorldMapDhJob job:pending.values())job.cancelled=true;if(running!=null)running.cancelled=true;pending.clear();ready.clear();jobs.clear();worker.interrupt();lock.notifyAll();}
    }
    public String failure(){return failure;}
    public int occupied(){synchronized(lock){return pending.size()+(running!=null&&!pending.containsValue(running)?1:0);}}
    private void expire(long now){
        var it=pending.entrySet().iterator();
        while(it.hasNext()){
            var entry=it.next();WorldMapDhJob job=entry.getValue();
            if(ready.containsKey(entry.getKey())){if(now-job.readyAt>5_000_000_000L){ready.remove(entry.getKey());it.remove();}continue;}
            if(now-job.created<=timeoutNanos)continue;
            job.cancelled=true;job.readyAt=now;jobs.remove(job);ready.put(entry.getKey(),result(job,new Object[0],"DH 查询超时"));
            if(running==job)worker.interrupt();
        }
    }
    private void run(){
        try{
            while(true){
                Thread.interrupted();WorldMapDhJob job=null;long wanted;
                synchronized(lock){
                    while(!closed&&jobs.isEmpty()&&cacheEpoch==epoch){try{lock.wait();}catch(InterruptedException ignored){}}
                    if(closed)return;wanted=epoch;
                    if(cacheEpoch==wanted){job=jobs.pollFirst();if(job!=null)running=job;}
                }
                if(cacheEpoch!=wanted){releaseCache();cacheEpoch=wanted;continue;}
                if(job==null)continue;
                Object[] points=new Object[0];String error=null;
                try{
                    if(!job.cancelled){
                        if(cacheSource!=job.source||cacheWrapper!=job.key.wrapper){releaseCache();cacheSource=job.source;cacheWrapper=job.key.wrapper;cache=cacheSource.createCache();}
                        if(!job.cancelled){points=job.source.query(job.key.wrapper,job.key.x,job.key.z,cache);if(points==null)points=new Object[0];if(points.length>MAX_POINTS)throw new IllegalArgumentException("DH column point budget");}
                    }
                }catch(Exception|LinkageError problem){points=new Object[0];error=message(problem);failure=error;}
                synchronized(lock){
                    running=null;
                    if(!closed&&!job.cancelled&&job.key.epoch==epoch&&pending.get(job.key)==job){job.readyAt=System.nanoTime();ready.put(job.key,result(job,points,error));}
                    lock.notifyAll();
                }
            }
        }finally{releaseCache();}
    }
    private static WorldMapDhResult result(WorldMapDhJob job,Object[] points,String error){WorldMapDhKey k=job.key;return new WorldMapDhResult(k.epoch,k.wrapper,k.x,k.z,points,error);}
    private void releaseCache(){
        Object old=cache;WorldMapDhSource source=cacheSource;cache=null;cacheSource=null;cacheWrapper=null;
        if(source!=null)try{source.clearCache(old);}catch(Exception|LinkageError problem){failure="DH 缓存释放失败："+message(problem);}
    }
    private static String message(Throwable problem){while(problem instanceof java.lang.reflect.InvocationTargetException&&problem.getCause()!=null)problem=problem.getCause();return problem.getClass().getSimpleName();}
    /** Test/application shutdown only. Logout uses invalidate and reuses this same thread. */
    @Override public void close(){synchronized(lock){closed=true;for(WorldMapDhJob j:pending.values())j.cancelled=true;if(running!=null)running.cancelled=true;jobs.clear();ready.clear();pending.clear();worker.interrupt();lock.notifyAll();}}
}

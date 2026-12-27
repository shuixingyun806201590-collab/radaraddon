package com.yourname.radaraddon.gps;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

/** Bounded coalescing queue. All filesystem operations and compression stay on a single low-priority worker. */
public final class GpsTileStore implements AutoCloseable {
    public static final int MAX_READS=32,MAX_READY=32,MAX_WRITES=64;
    private static final Set<GpsTileStore> STORES=Collections.newSetFromMap(new WeakHashMap<>());
    static {
        Runtime.getRuntime().addShutdownHook(new Thread(()->{
            GpsTileStore[] stores;synchronized(STORES){stores=STORES.toArray(GpsTileStore[]::new);}
            long deadline=System.nanoTime()+2_000_000_000L;
            for(GpsTileStore store:stores) {
                long remaining=Math.max(0,(deadline-System.nanoTime())/1_000_000L);
                if(!store.awaitWrites(remaining))System.err.println("[GPS] Shutdown budget expired; unsaved map tiles: "+store.pendingWrites()+"; "+store.status());
            }
        },"radaraddon-gps-io-shutdown"));
    }
    // Bounded, insertion-ordered slots allow the worker to select jobs under the store monitor without allocating.
    private final ArrayList<GpsTileRead> reads=new ArrayList<>(MAX_READS);
    private final ArrayList<GpsTileWrite> writes=new ArrayList<>(MAX_WRITES);
    private final ArrayDeque<GpsTileLoad> ready=new ArrayDeque<>();
    // Only private client snapshots may return here. Max 8 * 448 KiB, released on world change.
    private final ArrayDeque<GpsTileData> recycled=new ArrayDeque<>(8);
    private final Thread worker;
    private GpsTileRead activeRead;private GpsTileWrite activeWrite;
    private long epoch;private Path directory;private boolean closed;private String failure="";private int readTurns;
    public GpsTileStore(){worker=new Thread(this::run,"radaraddon-gps-io");worker.setDaemon(true);worker.setPriority(Thread.MIN_PRIORITY);synchronized(STORES){STORES.add(this);}worker.start();}
    public synchronized long beginSession(Path dir){directory=dir==null?null:dir.toAbsolutePath().normalize();epoch++;recycled.clear();reads.clear();ready.clear();notifyAll();return epoch;}
    public synchronized boolean request(Path dir,int lod,int rx,int rz,long token){
        return requestIn(dir,lod,rx,rz,token,false);
    }
    /** Server atlas: one store/session may read dimensions below its normalized world-owned root. */
    public synchronized boolean requestChild(Path dir,int lod,int rx,int rz,long token){
        return requestIn(dir,lod,rx,rz,token,true);
    }
    private boolean requestIn(Path dir,int lod,int rx,int rz,long token,boolean child){
        if(closed||token!=epoch||directory==null||dir==null||!GpsTileData.coordinates(lod,rx,rz))return false;
        Path target=dir.toAbsolutePath().normalize();
        if(child?!target.startsWith(directory):!directory.equals(target))return false;
        Path f=file(target,lod,rx,rz);
        if(activeRead!=null&&activeRead.file().equals(f)&&activeRead.epoch()==token)return true;
        for(int i=0;i<reads.size();i++)if(reads.get(i).file().equals(f))return true;
        for(GpsTileLoad item:ready)if(item.epoch()==token&&item.dir().equals(target)&&item.lod()==lod&&item.rx()==rx&&item.rz()==rz)return true;
        if(reads.size()+ready.size()+(activeRead==null?0:1)>=MAX_READS)return false;
        reads.add(new GpsTileRead(target,f,token,lod,rx,rz));notifyAll();return true;
    }
    public synchronized GpsTileLoad poll(){
        boolean wasFull=ready.size()==MAX_READY;
        GpsTileLoad next=ready.pollFirst();
        if(wasFull)notifyAll();
        return next;
    }
    private int writeIndex(Path file){
        for(int i=0;i<writes.size();i++)if(writes.get(i).file.equals(file))return i;
        return -1;
    }
    public synchronized boolean canSave(Path file){return !closed&&(writes.size()<MAX_WRITES||writeIndex(file.toAbsolutePath().normalize())>=0);}
    public synchronized boolean save(Path file,GpsTileData data){
        Path f=file.toAbsolutePath().normalize();int index=writeIndex(f);
        if(closed||(index<0&&writes.size()>=MAX_WRITES))return false;
        GpsTileWrite previous=index<0?null:writes.get(index);GpsTileData merged=previous==null?data:GpsTileCodec.merge(previous.data,data);
        return enqueue(index,previous,new GpsTileWrite(f,merged));
    }
    /** The client never lends live arrays to the worker. Reuse only *completed* writes.
     * If this key is already pending, allow coalescing but never modify that snapshot:
     * the worker may be saving it or merging it into a read outside the monitor. */
    public synchronized boolean saveCopy(Path file,int lod,int rx,int rz,
                                         int[] colors,short[] heights,byte[] quality,long[] mask) {
        Path target=file.toAbsolutePath().normalize();
        int index=writeIndex(target);
        if(closed || (index<0 && writes.size()>=MAX_WRITES))return false;
        if(colors.length!=GpsTileData.PIXELS || heights.length!=colors.length ||
                quality.length!=colors.length || mask.length!=4)throw new IllegalArgumentException("GPS tile array size");
        // Every LOD has the same fixed size. An idle slot is valid for any tile
        // after replacing all four planes, even when a flight never revisits a key.
        GpsTileData slot=recycled.pollLast(),copy;
        if(slot==null)copy=new GpsTileData(lod,rx,rz,colors,heights,quality,mask);
        else {
            copy=slot.rekeyCompleted(lod,rx,rz);
            System.arraycopy(colors,0,copy.colors(),0,colors.length);
            System.arraycopy(heights,0,copy.heights(),0,heights.length);
            System.arraycopy(quality,0,copy.quality(),0,quality.length);
            System.arraycopy(mask,0,copy.chunkMask(),0,4);
        }
        GpsTileWrite previous=index<0?null:writes.get(index);
        if(previous!=null)GpsTileCodec.fillMissing(previous.data,copy);
        GpsTileWrite next=new GpsTileWrite(target,copy);
        next.owned=true;
        return enqueue(index,previous,next);
    }
    private boolean enqueue(int index,GpsTileWrite previous,GpsTileWrite next){
        if(previous==null)writes.add(next);
        else {next.failures=previous.failures;next.retryAt=previous.retryAt;writes.set(index,next);}
        notifyAll();
        return true;
    }
    public synchronized int pendingWrites(){return writes.size();}
    public synchronized int pendingReads(){return reads.size()+(activeRead==null?0:1);}
    public synchronized String failure(){return failure;}
    public synchronized String status(){return failure.isEmpty()?"GPS缓存待写 "+writes.size()+" · 待读 "+pendingReads():failure+" · 待写 "+writes.size();}
    /** Shutdown-only wait. Normal ticks/logout must never wait for disk IO. No snapshot is discarded. */
    public synchronized boolean awaitWrites(long timeoutMillis){return await(false,timeoutMillis);}
    /** Shutdown-only backpressure: allows a caller to enqueue remaining dirty tiles within one deadline. */
    public synchronized boolean awaitWriteSlot(long timeoutMillis){return await(true,timeoutMillis);}
    private boolean await(boolean slot,long timeoutMillis){
        long budget=Math.max(0,Math.min(30_000,timeoutMillis))*1_000_000L,deadline=System.nanoTime()+budget;
        while(slot?writes.size()>=MAX_WRITES:!writes.isEmpty()){
            if(closed)return false;
            long remaining=deadline-System.nanoTime();if(remaining<=0)return false;
            try{wait(Math.max(1,remaining/1_000_000L));}catch(InterruptedException interrupted){Thread.currentThread().interrupt();return false;}
        }
        return !slot||!closed;
    }
    /** On timeout keep the worker and snapshots alive so the caller may retry/report instead of losing maps. */
    public synchronized boolean closeGracefully(long timeoutMillis){if(!awaitWrites(timeoutMillis))return false;close();return true;}
    private static Path file(Path dir,int lod,int rx,int rz){return dir.resolve("l"+lod+"_"+rx+"_"+rz+".bin");}
    static GpsTileWrite firstDueWrite(ArrayList<GpsTileWrite> pending,long now){
        for(int i=0;i<pending.size();i++){
            GpsTileWrite candidate=pending.get(i);
            if(candidate.retryAt<=now)return candidate;
        }
        return null;
    }
    private void run(){
        while(true){
            GpsTileRead read=null;GpsTileWrite write=null;
            synchronized(this){
                while(!closed){
                    long now=System.nanoTime();
                    if(readTurns<2&&!reads.isEmpty()&&ready.size()<MAX_READY){read=reads.remove(0);activeRead=read;readTurns++;break;}
                    write=firstDueWrite(writes,now);
                    if(write!=null){activeWrite=write;readTurns=0;break;}
                    if(!reads.isEmpty()&&ready.size()<MAX_READY){readTurns=0;continue;}
                    try{wait(250);}catch(InterruptedException interrupted){if(closed)return;}
                }
                if(closed)return;
            }
            if(read!=null)performRead(read);else if(write!=null)performWrite(write);
        }
    }
    private void performRead(GpsTileRead read){
        GpsTileData data=null;String error="";
        try{
            data=GpsTileCodec.read(read.file(),read.lod(),read.rx(),read.rz());
            GpsTileWrite pending;
            synchronized(this){int index=writeIndex(read.file());pending=index<0?null:writes.get(index);}
            // merge(null, pending) normally aliases pending. Never publish a reusable array.
            if(pending!=null){
                GpsTileData p=pending.data;
                data=data==null&&pending.owned
                        ?new GpsTileData(p.lod(),p.rx(),p.rz(),p.colors(),p.heights(),p.quality(),p.chunkMask())
                        :GpsTileCodec.merge(data,p);
            }
        }catch(IOException|RuntimeException e){error=message(e);}
        synchronized(this){activeRead=null;if(!closed&&read.epoch()==epoch&&ready.size()<MAX_READY)ready.add(new GpsTileLoad(read.dir(),read.epoch(),read.lod(),read.rx(),read.rz(),data,error));notifyAll();}
    }
    private void performWrite(GpsTileWrite write){
        String error="";try{GpsTileCodec.write(write.file,write.data);}catch(IOException|RuntimeException e){error=message(e);}
        synchronized(this){
            activeWrite=null;
            int index=writeIndex(write.file);
            GpsTileWrite current=index<0?null:writes.get(index);
            if(error.isEmpty()){
                if(current==write){
                    writes.remove(index);
                    if(write.owned && !closed && directory!=null && directory.equals(write.file.getParent())){
                        if(recycled.size()==8)recycled.removeFirst();
                        recycled.addLast(write.data);
                    }
                }
                if(!failure.isEmpty()){
                    boolean stillFailed=false;
                    for(int i=0;i<writes.size();i++)if(writes.get(i).failures>0){stillFailed=true;break;}
                    if(!stillFailed)failure="";
                }
            } else {
                if(current!=null){current.failures=Math.min(8,current.failures+1);current.retryAt=System.nanoTime()+(1L<<Math.min(5,current.failures))*1_000_000_000L;}
                failure="GPS保存失败，保留数据待重试："+error;
            }
            notifyAll();
        }
    }
    private static String message(Exception e){String s=e.getMessage();return s==null?e.getClass().getSimpleName():s.substring(0,Math.min(160,s.length()));}
    /** For tests/application shutdown only. Normal logout uses beginSession(null), preserving pending saves. */
    @Override public synchronized void close(){closed=true;recycled.clear();reads.clear();ready.clear();notifyAll();worker.interrupt();synchronized(STORES){STORES.remove(this);}}
}

package com.yourname.radaraddon.client.perf;

import java.util.HashMap;
import java.util.Map;

public final class MapUploadTimerCheck {
    static int checks;
    static void ok(boolean value, String message) { checks++; if (!value) throw new AssertionError(message); }
    static MapUploadTimer timer(MapUploadFakeQueries gl, long[] a, long[] r, int[] t, int[] g, boolean[] f) {
        return new MapUploadTimer(a, r, t, g, f, gl);
    }
    public static void main(String[] args) throws Exception {
        long[] sums = new long[7], results = new long[7]; int[] totals = new int[7];
        int[] goals = {2,2,2,2,2,2,2}; boolean[] finished = new boolean[7];
        var gl = new MapUploadFakeQueries(); var timer = timer(gl,sums,results,totals,goals,finished);
        ok(MapUploadTimer.ready(timer), "available backend"); ok(gl.live.size()==32,"bounded pair allocation");
        for(int i=0;i<20;i++){ok(MapUploadTimer.pre(timer),"pre keeps upload asynchronous");ok(MapUploadTimer.post(timer,i%7),"post does not wait");}
        ok(gl.stamps==32,"full ring skips sampling, not uploading");
        for(int t:totals)ok(t==0,"no fabricated result before availability");
        ok(MapUploadTimer.ready(timer),"poll unready");ok(gl.reads==0,"never read unready result");
        gl.readyEndOnly=true;MapUploadTimer.ready(timer);ok(gl.reads==0,"both endpoints must be ready");
        gl.ready=true;MapUploadTimer.ready(timer);
        for(int i=0;i<7;i++){ok(totals[i]==2,"no overshoot from queued samples");ok(finished[i],"real goal completed");ok(results[i]>=100,"GPU interval retained");ok(sums[i]/2==results[i],"exact original averaging");}
        MapUploadTimer.ready(timer);ok(gl.live.isEmpty(),"completed calibration releases queries");
        timer.close();ok(gl.live.isEmpty(),"double close safe");
        // Logout discards outstanding queries, retaining only already harvested original counters.
        gl=new MapUploadFakeQueries();sums=new long[7];results=new long[7];totals=new int[7];finished=new boolean[7];
        timer=timer(gl,sums,results,totals,goals,finished);MapUploadTimer.ready(timer);MapUploadTimer.pre(timer);MapUploadTimer.post(timer,0);
        MapUploadTimer.releaseAll();ok(gl.live.isEmpty(),"logout release pending");ok(totals[0]==0,"logout does not count stale pending sample");
        ok(MapUploadTimer.ready(timer),"same global benchmark can resume next session");
        var stable=timer;boolean[] other={true};Thread thread=new Thread(()->other[0]=MapUploadTimer.ready(stable));thread.start();thread.join();ok(!other[0],"wrong thread never touches GL");
        MapUploadTimer.ready(timer);MapUploadTimer.pre(timer);MapUploadTimer.post(timer,0);gl.ready=true;MapUploadTimer.ready(timer);ok(totals[0]==1,"fresh session sample");
        MapUploadTimer.pre(timer);gl.throwStamp=true;ok(!MapUploadTimer.post(timer,0),"post exception asks caller for original timer");ok(gl.live.isEmpty(),"failure releases pending queries");ok(!MapUploadTimer.ready(timer),"failed backend stays disabled");
        MapUploadTimer[] held=new MapUploadTimer[5];MapUploadFakeQueries[] backends=new MapUploadFakeQueries[5];
        for(int i=0;i<5;i++){backends[i]=new MapUploadFakeQueries();held[i]=timer(backends[i],new long[7],new long[7],new int[7],goals,new boolean[7]);ok(MapUploadTimer.ready(held[i])==(i<4),"bounded live states");}
        ok(backends[4].live.isEmpty(),"overflow backend does not allocate");MapUploadTimer.releaseAll();
        for(var backend:backends)ok(backend.live.isEmpty(),"release registry");
        ok(MapUploadTimer.ready(held[4]),"capacity fallback can recover");MapUploadTimer.releaseAll();
        var cleanup = new MapUploadFakeQueries();
        var cleanupTimer=timer(cleanup,new long[7],new long[7],new int[7],goals,new boolean[7]);
        MapUploadTimer.ready(cleanupTimer);cleanup.throwDelete=true;MapUploadTimer.releaseAll();
        ok(!MapUploadTimer.ready(cleanupTimer),"lost context cleanup disables retry");
        ok(cleanup.live.isEmpty(),"cleanup attempts every query even after a failure");
        ok(MapUploadTimer.create(new long[7],new long[7],new int[7],new int[7],new boolean[7])==null,"reject zero goals");
        ok(!MapUploadTimer.ready(null)&&!MapUploadTimer.pre(null)&&!MapUploadTimer.post(null,0),"null bridge fallback");
        System.out.println("PASS "+checks+" map calibration state checks");
    }
}

final class MapUploadFakeQueries implements MapUploadQueries {
    final Map<Integer,Long> live=new HashMap<>();int next,stamps,reads;boolean ready,readyEndOnly,throwStamp,throwDelete;
    public int create(){int id=++next;live.put(id,0L);return id;}
    public void stamp(int id){if(throwStamp)throw new IllegalStateException("injected timestamp failure");live.put(id,++stamps*100L);}
    public boolean available(int id){return ready || (readyEndOnly && (id&1)==0);}
    public long result(int id){if(!available(id))throw new AssertionError("blocking read");reads++;return live.get(id);}
    public void delete(int id){if(live.remove(id)==null)throw new AssertionError("double delete");if(throwDelete)throw new IllegalStateException("injected deletion failure");}
}

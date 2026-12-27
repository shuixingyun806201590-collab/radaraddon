package com.yourname.radaraddon.dhground;
import com.yourname.radaraddon.world.FlightVisualBudget;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Tests exact production scheduler and policy, but uses test-only completed futures. */
public final class R2VisualQueueCheck {
    private static int checked;
    static void ok(boolean condition, String message) {
        checked++;
        if (!condition) throw new AssertionError(message);
    }
    static final class Fake implements DhGroundObjectPrepareBackend<Object> {
        double mspt = 28;
        int acquired, released, ready, failed, actual;
        final Map<Integer, CompletableFuture<Boolean>> jobs = new HashMap<>();
        final Set<Integer> captured = new HashSet<>();
        @Override public boolean wanted(Object world, int x, int z) { return true; }
        @Override public boolean captured(Object world, int x, int z) { return captured.contains(x); }
        @Override public double millisPerTick(Object world) { return mspt; }
        @Override public CompletableFuture<Boolean> acquire(Object world, int x, int z, long ticket, boolean real) {
            acquired++; if(real) actual++;
            var future = new CompletableFuture<Boolean>();
            jobs.put(x, future); return future;
        }
        @Override public void ready(Object world,int x,int z,long tick) { ready++; }
        @Override public void release(Object world,int x,int z,long ticket) { released++; }
        @Override public void failure(Object world,int x,int z,Throwable error) { failed++; }
        void complete(int x){jobs.get(x).complete(true);}
    }
    static final Object WORLD = new Object();
    static UUID owner(int x) { return new UUID(2, x); }
    static void step(DhGroundObjectPrepareQueue<Object> queue, Fake backend, long tick, boolean low) {
        queue.tick(tick, FlightVisualBudget.concurrency(2, low),
                    FlightVisualBudget.maxMspt(35, low, tick, 0));
    }
    static void policy() {
        for (int n=1;n<=4;n++) {
            ok(FlightVisualBudget.concurrency(n, false)==n, "normal concurrency");
            ok(FlightVisualBudget.concurrency(n, true)==1, "flight cap 1");
        }
        for (double n : new double[]{10,18,24,35,45}) {
            ok(FlightVisualBudget.maxMspt(n,false,121,0)==n, "normal mspt");
            ok(FlightVisualBudget.maxMspt(n,true,121,0)==Math.min(n,24), "low mspt cap");
        }
        ok(FlightVisualBudget.concurrency(0,true)==0,"configured zero stays disabled");
        ok(FlightVisualBudget.maxMspt(20,true,37,0)==20,"stricter limit retained");
        ok(FlightVisualBudget.maxMspt(35,true,200,0)==35,"POI escape tick");
        ok(FlightVisualBudget.maxMspt(35,true,200,100)==24,"object producer stays staggered");
        ok(FlightVisualBudget.maxMspt(35,true,100,100)==35,"object escape tick");
        ok(FlightVisualBudget.maxMspt(35,true,100,0)==24,"POI producer stays staggered");
        ok(FlightVisualBudget.maxMspt(20,true,200,0)==20,"escape does not override stricter configured limit");
        ok(FlightVisualBudget.maxMspt(35,true,-200,0)==35,"negative tick modulo safe");
    }
    static void objectStarts(int memory, int pressure, double mspt, int expected) {
        Fake b=new Fake(); b.mspt=mspt;
        var q=new DhGroundObjectPrepareQueue<Object>(b);
        boolean flying=pressure!=0;
        for(int t=1; t<=2600; t++) {
            int next=b.acquired;
            ok(q.offer(WORLD,next,0,0,t,null),"renew pending object");
            q.tick(t,FlightVisualBudget.concurrency(2,flying),FlightVisualBudget.maxMspt(35,flying,t,100),
                    1,DhGroundObjectPrepareQueue.yieldNewTerrain(t,memory,pressure));
            if(b.acquired>next) {
                b.complete(next);
                b.captured.add(next);
            }
        }
        q.clear();
        ok(b.acquired==expected && b.released==expected && b.failed==0,"object starts and releases "+b.acquired+"/"+expected);
    }
    static void memoryAdmission() {
        objectStarts(0,0,15,2600);
        objectStarts(1,0,15,1300);
        objectStarts(1,1,15,1300);
        objectStarts(1,2,15,650);
        objectStarts(1,2,28,13); // every staggered low-flight recovery tick
        objectStarts(1,2,36,0);
        objectStarts(2,0,15,0);
        objectStarts(2,2,15,0);
        Fake b=new Fake(); var q=new DhGroundObjectPrepareQueue<Object>(b);
        q.offer(WORLD,91,0,0,1,owner(91));
        q.tick(1,1,35,1,DhGroundObjectPrepareQueue.yieldNewTerrain(1,2,0));
        ok(b.actual==1,"critical blocks only optional visual starts, not a construction lease");
        q.clear();
    }
    static void deferAndResume() {
        Fake b=new Fake(); var q=new DhGroundObjectPrepareQueue<Object>(b);
        ok(q.offer(WORLD,1,0,1,0,owner(1)),"hold first");
        ok(q.offer(WORLD,2,0,2,0,owner(2)),"hold second");
        step(q,b,1,true);
        ok(q.started==0 && q.pendingCount()==2 && q.pressureTicks==1,"not start when mspt28");
        b.mspt=24.001;step(q,b,2,true);ok(q.started==0,"precise 24ms boundary");
        b.mspt=24;step(q,b,3,true);
        ok(q.started==1 && q.inFlightCount()==1 && q.pendingCount()==1,"admit one");
        step(q,b,4,true);ok(q.started==1 && q.pendingCount()==1,"defer subsequent");
        ok(q.offer(WORLD,1,0,1,5,owner(1)),"renew owner");
        b.complete(1);step(q,b,5,true);
        ok(q.holdsReady(WORLD,1,0,owner(1),5),"already running finishes");
        ok(b.ready>0,"notify completion");
        ok(q.started==2 && q.inFlightCount()==1,"second request starts after first");
        ok(b.actual==2,"owner requests retain physical=true");
        b.captured.add(1);q.releaseOwner(WORLD,1,0,owner(1));step(q,b,6,true);
        ok(q.completed==1 && b.released>=1,"release completion under throttle");
        ok(q.inFlightCount()==1,"second still in flight");
        b.mspt=35;b.complete(2);step(q,b,7,false);
        ok(q.holdsReady(WORLD,2,0,owner(2),7),"normal restored");
        b.captured.add(2);q.releaseOwner(WORLD,2,0,owner(2));step(q,b,8,false);
        ok(q.completed==2 && q.activeCount()==0 && q.inFlightCount()==0
            && q.pendingCount()==0,"no leak");
        ok(b.failed==0,"no introduced failures");
    }
    static void activeMustNotCancel() {
        Fake b=new Fake();b.mspt=15;
        var q=new DhGroundObjectPrepareQueue<Object>(b);
        q.offer(WORLD,11,0,1,0,owner(11));
        q.offer(WORLD,12,0,2,0,owner(12));
        step(q,b,1,false);step(q,b,2,false);
        ok(q.started==2 && q.inFlightCount()==2,"old parallel requests");
        step(q,b,3,true);
        ok(q.inFlightCount()==2 && q.cancelled==0,"new policy never cancels existing");
        b.complete(11);step(q,b,4,true);
        ok(q.inFlightCount()==1,"completed request no longer consumes slot");
        q.closeWorld(WORLD);
        ok(q.activeCount()==0 && q.pendingCount()==0 && b.released==2,"world cleanup");
    }
    static void heldPendingSurvives() {
        Fake b=new Fake();var q=new DhGroundObjectPrepareQueue<Object>(b);
        ok(q.offer(WORLD,51,0,1,0,owner(51)),"start pending");
        for(long t=1;t<200;t++) {
            ok(q.offer(WORLD,51,0,1,t,owner(51)),"owner may renew");
            step(q,b,t,true);
        }
        ok(q.pendingCount()==1 && q.cancelled==0 && q.timedOut==0,
           "deferred request never spuriously expires while renewed");
        ok(q.offer(WORLD,51,0,1,200,owner(51)),"renew on escape tick");
        step(q,b,200,true);
        ok(q.inFlightCount()==1 && q.pendingCount()==0,"staggered recovery starts one FULL request");
        b.complete(51);step(q,b,201,true);
        ok(q.holdsReady(WORLD,51,0,owner(51),201),"recovered FULL preserves owner");
        b.captured.add(51);q.releaseOwner(WORLD,51,0,owner(51));step(q,b,202,true);
        ok(q.completed==1 && q.activeCount()==0 && b.released==1,"recovered request releases ticket");
        q.clear();
        ok(q.activeCount()==0 && q.pendingCount()==0 && b.released==1,"shutdown cleanup");
        Fake busy=new Fake(); busy.mspt=36;
        var second=new DhGroundObjectPrepareQueue<Object>(busy);
        ok(second.offer(WORLD,52,0,1,0,owner(52)),"overbudget held");
        ok(second.offer(WORLD,52,0,1,200,owner(52)),"overbudget owner renewed");
        step(second,busy,200,true);
        ok(second.started==0 && second.pendingCount()==1,"escape never bypasses configured 35ms threshold");
        second.clear();
    }
    public static void main(String[] args) {
        if (args.length>0 && args[0].equals("disabled")) {
            ok(FlightVisualBudget.concurrency(2,true)==2, "R2 opt-out concurrency");
            ok(FlightVisualBudget.maxMspt(35,true,121,0)==35, "R2 opt-out mspt");
            ok(FlightVisualBudget.maxMspt(35,true,200,0)==35, "R2 opt-out escape equivalent");
            Fake b=new Fake(); var q=new DhGroundObjectPrepareQueue<Object>(b);
            b.mspt=28;
            q.offer(WORLD,91,0,1,0,owner(91));
            q.offer(WORLD,92,0,2,0,owner(92));
            step(q,b,1,true);step(q,b,2,true);
            ok(q.started==2 && q.inFlightCount()==2, "opt-out admits original two");
            q.clear();ok(b.released==2 && q.activeCount()==0,"opt-out cleanup");
            System.out.println("PASS "+checked+" opt-out assertions");return;
        }
        policy();memoryAdmission();deferAndResume();activeMustNotCancel();heldPendingSurvives();
        System.out.println("PASS "+checked+" R2 production queue and policy assertions, fake-world future fixture; NOT Forge/FPS");
    }
}

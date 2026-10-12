package com.yourname.radaraddon.flight.prediction;

import com.yourname.radaraddon.flight.*;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** One shared daemon, at most 64 launch keys, latest version replaces pending/running work.
 * Pure calculation only. Poll never waits for computation. Owner must close at world/session end.
 */
public final class FlightPredictionService implements AutoCloseable {
    public static final int CAPACITY=64;
    public static final long INTERVAL_NANOS=200_000_000L, RETAIN_NANOS=2_000_000_000L;
    private final Map<PredictionKey,PredictionSlot> slots=new LinkedHashMap<>();
    private final Thread worker;
    private volatile boolean closed;
    public FlightPredictionService() {
        worker=new Thread(this::run,"radar-munition-prediction"); worker.setDaemon(true); worker.start();
    }
    /** Nonblocking admission, false for stale versions/capacity/closed service. */
    public synchronized boolean submit(PredictionRequest request) {
        if(closed)return false;
        long now=System.nanoTime();
        slots.entrySet().removeIf(e->now-e.getValue().lastUseNanos>RETAIN_NANOS);
        PredictionSlot slot=slots.get(request.key);
        if(slot==null) {
            if(slots.size()>=CAPACITY)return false;
            slot=new PredictionSlot(); slot.nextStartNanos=now; slots.put(request.key,slot);
        } else if(request.generation<slot.latest.generation || (request.generation==slot.latest.generation && request.version<=slot.latest.version))return false;
        slot.latest=request; slot.pending=true; slot.lastUseNanos=now;
        notifyAll(); return true;
    }
    public synchronized PredictionResult poll(PredictionKey key,long generation,long version,long maxAgeNanos) {
        PredictionSlot slot=slots.get(key);
        if(slot==null || slot.result==null || slot.latest.generation!=generation || slot.latest.version!=version)return null;
        PredictionResult result=slot.result;
        return result.generation==generation && result.version==version && result.fresh(System.nanoTime(),maxAgeNanos)?result:null;
    }
    public synchronized int size() { return slots.size(); }
    public synchronized void cancel(PredictionKey key) { slots.remove(key); notifyAll(); }
    public synchronized void clearSession(UUID session) { slots.keySet().removeIf(k->k.session().equals(session)); notifyAll(); }
    public synchronized void clearDimension(UUID session,String dimension) {
        slots.keySet().removeIf(k->k.session().equals(session)&&k.dimension().equals(dimension)); notifyAll();
    }
    @Override public synchronized void close() { closed=true; slots.clear(); worker.interrupt(); notifyAll(); }

    private void run() {
        while(!closed) {
            PredictionRequest request=null;
            synchronized(this) {
                long now=System.nanoTime(),wait=INTERVAL_NANOS;
                slots.entrySet().removeIf(e->now-e.getValue().lastUseNanos>RETAIN_NANOS);
                for(PredictionSlot slot:slots.values())if(slot.pending) {
                    long remaining=slot.nextStartNanos-now;
                    if(remaining<=0) { request=slot.latest; slot.pending=false; slot.nextStartNanos=now+INTERVAL_NANOS; break; }
                    wait=Math.min(wait,remaining);
                }
                if(request!=null) { PredictionSlot selected=slots.remove(request.key); slots.put(request.key,selected); }
                if(request==null) {
                    try { wait(Math.max(1,wait/1_000_000L)); } catch(InterruptedException e) { if(closed)return; }
                    continue;
                }
            }
            PredictionResult result=calculate(request);
            synchronized(this) {
                PredictionSlot slot=slots.get(request.key);
                if(!closed && slot!=null && slot.latest==request && result!=null)slot.result=result;
            }
        }
    }
    private synchronized boolean current(PredictionRequest request) {
        PredictionSlot slot=slots.get(request.key);
        return !closed && slot!=null && slot.latest==request;
    }
    private PredictionResult calculate(PredictionRequest request) {
        MunitionState state=new MunitionState(); state.copyFrom(request.state);
        EnvironmentSnapshot environment=new EnvironmentSnapshot(); environment.copyFrom(request.environment);
        FlightStepResult result=new FlightStepResult(); FlightScratch scratch=new FlightScratch();
        double[] x=new double[request.ticks+1],y=new double[x.length],z=new double[x.length];
        x[0]=state.positionX; y[0]=state.positionY; z[0]=state.positionZ;
        int status=PredictionResult.HORIZON,points=1;
        boolean unknown=false;
        for(int tick=0;tick<request.ticks;tick++) {
            if(!current(request))return null;
            if(state.elapsedSeconds>=request.profile.lifetimeSeconds) { status=PredictionResult.LIFETIME; break; }
            FlightKernel.sampleEnvironment(request.seed,request.startTick+tick,state.positionY,environment);
            FlightKernel.step(request.profile,state,request.command,environment,result,scratch);
            if(!result.valid) { status=PredictionResult.INVALID; break; }
            boolean hit=false;
            for(int step=1;step<=4;step++) {
                double fraction=request.terrain.intersect(result.pathX[step-1],result.pathY[step-1],result.pathZ[step-1],
                        result.pathX[step],result.pathY[step],result.pathZ[step]);
                if(Double.isNaN(fraction))unknown=true;
                else if(fraction>=0) {
                    x[points]=result.pathX[step-1]+fraction*(result.pathX[step]-result.pathX[step-1]);
                    y[points]=result.pathY[step-1]+fraction*(result.pathY[step]-result.pathY[step-1]);
                    z[points]=result.pathZ[step-1]+fraction*(result.pathZ[step]-result.pathZ[step-1]);
                    points++; status=unknown?PredictionResult.UNKNOWN_TERRAIN:PredictionResult.APPROXIMATE_HIT;
                    hit=true; break;
                }
            }
            if(hit)break; // End state remains the last fully integrated tick, not a fabricated impact velocity.
            state.copyFrom(result.nextState);
            x[points]=state.positionX; y[points]=state.positionY; z[points]=state.positionZ; points++;
        }
        if(unknown && status!=PredictionResult.INVALID)status=PredictionResult.UNKNOWN_TERRAIN;
        return new PredictionResult(request,status,points,x,y,z,state);
    }
}

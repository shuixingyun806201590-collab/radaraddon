package com.yourname.radaraddon.flight.prediction;

import com.yourname.radaraddon.flight.MunitionState;

/** Read-only trajectory. A coarse height hit is approximate and cannot certify a safe release. */
public final class PredictionResult {
    public static final int HORIZON=0, APPROXIMATE_HIT=1, UNKNOWN_TERRAIN=2, INVALID=3, LIFETIME=4;
    public final PredictionKey key;
    public final long version,generation,capturedNanos,completedNanos;
    public final int status,points;
    public final boolean dynamicWind;
    private final double[] x,y,z;
    private final MunitionState end=new MunitionState();
    PredictionResult(PredictionRequest request,int status,int points,double[] x,double[] y,double[] z,MunitionState end) {
        key=request.key; version=request.version; generation=request.generation; capturedNanos=request.capturedNanos;
        completedNanos=System.nanoTime(); dynamicWind=request.environment.gustAmplitude>0;
        this.status=status; this.points=points; this.x=x; this.y=y; this.z=z; this.end.copyFrom(end);
    }
    public boolean fresh(long nowNanos,long maxAgeNanos) { return maxAgeNanos>=0 && nowNanos-capturedNanos>=0 && nowNanos-capturedNanos<=maxAgeNanos; }
    public double x(int i) { check(i); return x[i]; }
    public double y(int i) { check(i); return y[i]; }
    public double z(int i) { check(i); return z[i]; }
    public void copyEndState(MunitionState out) { out.copyFrom(end); }
    private void check(int i) { if(i<0||i>=points)throw new IndexOutOfBoundsException(i); }
}

package com.yourname.radaraddon.limb.core;

/** Ephemeral requests, using the planner's simulation clock. A held target cannot grant support. */
public final class FootOrders {
    public final double[][] goal;
    public final boolean[] free,active;
    public final double[] until;
    public final String[] reason;
    public final double[] showUntil;
    public final java.util.UUID[] player;
    public FootOrders(int n){
        goal=new double[n][]; free=new boolean[n]; until=new double[n]; active=new boolean[n];
        reason=new String[n];showUntil=new double[n];player=new java.util.UUID[n];
    }
    public void set(int i,double[] target,boolean drag,double now){
        goal[i]=target; free[i]=drag; until[i]=now+(drag?.4:2);
        showUntil[i]=now+2.5;reason[i]="检查落点";
    }
    public void cancel(int i){goal[i]=null;until[i]=Double.NEGATIVE_INFINITY;}
    public void cancelAll(){for(int i=0;i<goal.length;i++)cancel(i);}
}

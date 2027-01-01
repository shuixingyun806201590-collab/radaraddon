package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.vehicle.wheel.TrackLoop;
import java.util.WeakHashMap;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * Client render thread. Only leaders own rows, keyed weakly. Up to 16 rows,
 * 128 shoes each, 24 quads/shoe, 15 floats/quad (under 3 MiB for transformed data).
 * Never hold a world, BE, GL handle or consumer in a cached value.
 */
final class TrackPlateCache {
    private static final int MAX_ROWS=16, MAX_LINKS=128;
    private static final WeakHashMap<Object,TrackPlateCache> ROWS = new WeakHashMap<>();
    private static long frame = Long.MIN_VALUE, owner;
    private static boolean taken;
    private static final long[] waiting = new long[MAX_ROWS];
    private static int queued;
    private static long sweep = Long.MIN_VALUE;
    private boolean deferred;
    static long rows,layoutNs,layouts,layoutHits,meshBuilds,admitted,denied,leafHits,leafUpdates,drawNs,links;
    static long solves, exactSolves, farRows, meshNs;
    private int capacity;
    private TrackLoop shape;
    private double[] finalY,finalZ,finalAngle;
    private long layoutKey,layoutStamp;
    private double phase;
    private int finalCount;

    static void clear() {
        ROWS.clear();
        frame = sweep = Long.MIN_VALUE;
        owner = queued = 0;
        taken = false;
        java.util.Arrays.fill(waiting, 0);
    }
    static void remove(Object leader) { ROWS.remove(leader); }

    static TrackPlateCache existing(Object owner) {return ROWS.get(owner);}

    int reusable(long key,double currentPhase,long stamp,int lod) {
        long age=stamp-layoutStamp;
        if (key!=layoutKey || age<0 || finalCount==0) return 0;
        long interval=currentPhase==phase ? (lod==0 ? 100_000_000L : 240_000_000L)
                : lod==2 ? 66_000_000L : lod==1 ? 33_000_000L : 0;
        return age<interval ? finalCount : 0;
    }

    void remember(long key,double phase,long stamp,int count,double[] y,double[] z,double[] a) {
        if (finalY==null || finalY.length<count) {
            finalY=new double[count]; finalZ=new double[count]; finalAngle=new double[count];
        }
        copy(count,y,z,a,finalY,finalZ,finalAngle);
        finalCount=count;
        layoutStamp=stamp;
        layoutKey=key;
        this.phase=phase;
    }

    void restore(double[] y,double[] z,double[] a) {
        copy(finalCount,finalY,finalZ,finalAngle,y,z,a);
        layoutHits++;
    }
    private int size;
    private double distance;
    private boolean interleaved;
    private double[] ys,zs,angles;
    private float[] y,z,angle,vertices;
    private int[] present;
    private final Matrix4f parent = new Matrix4f(), view = new Matrix4f(), projection = new Matrix4f();
    private final Matrix3f normal = new Matrix3f();
    private final Matrix4f seenParent = new Matrix4f(), seenView = new Matrix4f(), seenProjection = new Matrix4f();
    private final Matrix3f seenNormal = new Matrix3f();
    private boolean observed, seenCull;
    private long lastObservation;
    private double seenDistance;
    private TrackRigidMesh mesh;
    private float px,py,pz;
    private boolean cull;
    private int stride;
    private long touched;
    private boolean writable;
    private long hull, now;

    static TrackPlateCache row(Object leader, long ship, long stamp, int n) {
        if (n <= 0 || n > MAX_LINKS) return null;
        TrackPlateCache row = ROWS.get(leader);
        if (row != null && row.hull != ship) {
            ROWS.remove(leader);
            row = null;
        }
        if (row==null) {
            if (ROWS.size() >= MAX_ROWS) {
                // Evict only cold rows. Never let a busy scene churn the resident set.
                if (sweep==stamp) return null;
                sweep=stamp;
                ROWS.values().removeIf(c -> stamp - c.touched > 1_000_000_000L);
                if (ROWS.size() >= MAX_ROWS) return null;
            }
            row = new TrackPlateCache();
            ROWS.put(leader,row);
        }
        row.touched=stamp;
        row.hull=ship;
        row.now=stamp;
        row.writable=false;
        row.deferred=false;
        if (row.capacity<n) {
            if (!row.claim()) return null;
            row.capacity=n; row.finalCount=0;
            row.ys=new double[n]; row.zs=new double[n]; row.angles=new double[n];
            row.y=new float[n]; row.z=new float[n]; row.angle=new float[n];
            row.present=new int[n];
            row.vertices=null; row.mesh=null; row.shape=null;
        }
        return row;
    }

    // A missed grant renders through the original exact path. Never replay another
    // pose, delay input, skip drawing, or throttle live damage/lighting updates.
    private boolean claim() {
        if (deferred) return false;
        if (now!=frame) {
            frame=now;
            taken=false;
            // Rotate among pending hulls. One continuously moving hull must not
            // occupy every admission when several tanks enter view together.
            if (queued!=0) {
                owner=waiting[0];
                System.arraycopy(waiting,1,waiting,0,--queued);
            } else owner=hull;
        }
        if (owner!=hull) {
            deferred=true;
            denied++;
            for (int i=0; i<queued; i++) if (waiting[i]==hull) return false;
            if (queued<MAX_ROWS) waiting[queued++]=hull;
            return false;
        }
        if (!taken) { taken=true; admitted++; }
        writable=true;
        return true;
    }

    // Only the immutable, unperturbed centreline is reusable. The moving upper
    // run, chain tension, lighting and damage are always applied by TrackRenderer.
    static void layout(TrackPlateCache row, TrackLoop loop, double dist, int n,
                       double[] y,double[] z,double[] a,boolean il) {
        if(row!=null && row.shape==loop && row.distance==dist && row.size==n && row.interleaved==il) {
            copy(n,row.ys,row.zs,row.angles,y,z,a);
            layoutHits++;
            return;
        }
        layouts++;
        loop.links(dist,n,y,z,a,il);
        if(row==null) return;
        row.shape=loop; row.distance=dist; row.size=n; row.interleaved=il;
        copy(n,y,z,a,row.ys,row.zs,row.angles);
    }

    private static void copy(int n,double[] y,double[] z,double[] a,double[] toY,double[] toZ,double[] toA) {
        System.arraycopy(y,0,toY,0,n);
        System.arraycopy(z,0,toZ,0,n);
        System.arraycopy(a,0,toA,0,n);
    }

    // Writing hundreds of transformed vertices every time a VS pose changes costs
    // more than drawing directly. Require two distinct identical observations first.
    // Do not invalidate reusable data from a previous pose until a grant exists.
    boolean stable(PoseStack.Pose pose, Matrix4f mv, Matrix4f proj) {
        boolean clipped = mv != null;
        if (observed && seenDistance == distance && seenCull == clipped
                && seenParent.equals(pose.pose()) && seenNormal.equals(pose.normal())
                && (!clipped || (seenView.equals(mv) && seenProjection.equals(proj))))
            return lastObservation != now;
        observed = true;
        lastObservation = now;
        seenDistance = distance;
        seenCull = clipped;
        seenParent.set(pose.pose());
        seenNormal.set(pose.normal());
        if (clipped) { seenView.set(mv); seenProjection.set(proj); }
        return false;
    }

    // Replay only under EXACT camera, pose and projection equality. UV and face
    // order belong to the mesh. Light, overlay and tint are supplied on replay.
    boolean prepare(PoseStack.Pose pose, TrackRigidMesh source, Matrix4f mv, Matrix4f proj,
                    float pivotX,float pivotY,float pivotZ) {
        if (source.faces() > 24 || source.faces()==0) return false;
        boolean clipped = mv != null;
        if (mesh==source && parent.equals(pose.pose()) && normal.equals(pose.normal())
                && cull==clipped && (!clipped || (view.equals(mv) && projection.equals(proj)))
                && px==pivotX && py==pivotY && pz==pivotZ) return true;
        if (!writable && !claim()) return false;
        mesh=source; parent.set(pose.pose()); normal.set(pose.normal());
        px=pivotX; py=pivotY; pz=pivotZ;
        cull=clipped;
        if (cull) { view.set(mv); projection.set(proj); }
        stride=mesh.faces()*15;
        if (vertices==null || vertices.length < capacity*stride) vertices=new float[capacity*stride];
        java.util.Arrays.fill(present, -1);
        return true;
    }

    boolean hit(int k,float localY,float localZ,float rot) {
        return present[k]!=-1 && y[k]==localY && z[k]==localZ && angle[k]==rot;
    }
    int faces(int k) { return present[k]; }
    float[] data() { return vertices; }
    int offset(int k) { return k*stride; }

    boolean begin(int k,float localY,float localZ,float rot) {
        if(!writable && !claim()) return false;
        present[k]=-1; y[k]=localY; z[k]=localZ; angle[k]=rot;
        return true;
    }
    void finish(int k,int mask) { present[k]=mask; }
}

package com.yourname.radaraddon.campaign.road;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInput;
import java.io.DataInputStream;
import java.io.DataOutput;
import java.io.DataOutputStream;
import java.io.IOException;

/** Graph ⇄ bytes (new SavedData blob of RD-1; version-tagged, bounds-checked on read; never touches the old campaign schema). */
public final class RoadSerial {
    static final int MAGIC = 0x52445231, VERSION = 1, MAX_VERTICES = 4096, MAX_EDGES = 4096, MAX_POINTS = 200_000;

    private RoadSerial() {}

    public static byte[] toBytes(RoadGraph g) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            write(g, new DataOutputStream(bytes));
            return bytes.toByteArray();
        } catch (IOException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /**
     * RD-13: ids of the edges whose centerline takes its profile by arc length ({@link RoadEdge#arcProfile}), saved beside the graph
     * under a key of its own: the graph's bytes stay as they were, so an older jar still reads them (and lays those edges as before).
     */
    public static int[] arcEdges(RoadGraph g) {
        return g.edges.stream().filter(e -> e.arcProfile).mapToInt(e -> e.id).toArray();
    }

    /** RD-13: marks the edges {@link #arcEdges(RoadGraph)} saved; ids not in the graph are ignored. */
    public static void arcEdges(RoadGraph g, int[] ids) {
        java.util.Set<Integer> set = new java.util.HashSet<>();
        for (int id : ids) set.add(id);
        for (RoadEdge e : g.edges) e.arcProfile = set.contains(e.id);
    }

    public static RoadGraph fromBytes(byte[] b) throws IOException {
        return read(new DataInputStream(new ByteArrayInputStream(b)));
    }

    public static void write(RoadGraph g, DataOutput out) throws IOException {
        out.writeInt(MAGIC);
        out.writeInt(VERSION);
        out.writeLong(g.signature);
        out.writeInt(g.nextEdge);
        out.writeLong(g.planNanos);
        out.writeInt(g.planExpansions);
        out.writeInt(g.planProbes);
        out.writeInt(g.vertices.size());
        for (RoadVertex v : g.vertices) { out.writeInt(v.id); out.writeInt(v.x); out.writeInt(v.z); out.writeInt(v.kind); }
        out.writeInt(g.edges.size());
        for (RoadEdge e : g.edges) {
            out.writeInt(e.id); out.writeInt(e.a); out.writeInt(e.b); out.writeInt(e.state);
            out.writeInt(e.px.length);
            for (int i = 0; i < e.px.length; i++) { out.writeInt(e.px[i]); out.writeInt(e.pz[i]); out.writeInt(e.py[i]); out.writeByte(e.kind[i]); }
            out.writeDouble(e.straight); out.writeDouble(e.length);
            out.writeInt(e.bridges); out.writeInt(e.bridgeBlocks); out.writeInt(e.cutBlocks); out.writeInt(e.fillBlocks); out.writeInt(e.expansions);
            out.writeInt(e.done.length);
            for (long w : e.done) out.writeLong(w);
            out.writeInt(e.blockedSections);
        }
    }

    public static RoadGraph read(DataInput in) throws IOException {
        if (in.readInt() != MAGIC) throw new IOException("not a road graph");
        int version = in.readInt();
        if (version != VERSION) throw new IOException("road graph version " + version);
        RoadGraph g = new RoadGraph();
        g.signature = in.readLong();
        g.nextEdge = in.readInt();
        g.planNanos = in.readLong();
        g.planExpansions = in.readInt();
        g.planProbes = in.readInt();
        int nv = in.readInt();
        if (nv < 0 || nv > MAX_VERTICES) throw new IOException("vertices " + nv);
        for (int i = 0; i < nv; i++) g.vertices.add(new RoadVertex(in.readInt(), in.readInt(), in.readInt(), in.readInt()));
        int ne = in.readInt();
        if (ne < 0 || ne > MAX_EDGES) throw new IOException("edges " + ne);
        for (int k = 0; k < ne; k++) {
            RoadEdge e = new RoadEdge();
            e.id = in.readInt(); e.a = in.readInt(); e.b = in.readInt(); e.state = in.readInt();
            if (e.state < 0 || e.state >= RoadEdge.STATES.length) throw new IOException("edge state " + e.state);
            int n = in.readInt();
            if (n < 0 || n > MAX_POINTS) throw new IOException("points " + n);
            e.px = new int[n]; e.pz = new int[n]; e.py = new int[n]; e.kind = new byte[n];
            for (int i = 0; i < n; i++) { e.px[i] = in.readInt(); e.pz[i] = in.readInt(); e.py[i] = in.readInt(); e.kind[i] = in.readByte(); }
            e.straight = in.readDouble(); e.length = in.readDouble();
            e.bridges = in.readInt(); e.bridgeBlocks = in.readInt(); e.cutBlocks = in.readInt(); e.fillBlocks = in.readInt(); e.expansions = in.readInt();
            int nd = in.readInt();
            if (nd < 0 || nd > MAX_POINTS) throw new IOException("done " + nd);
            e.done = new long[nd];
            for (int i = 0; i < nd; i++) e.done[i] = in.readLong();
            e.blockedSections = in.readInt();
            g.edges.add(e);
            g.nextEdge = Math.max(g.nextEdge, e.id + 1);
        }
        return g;
    }
}

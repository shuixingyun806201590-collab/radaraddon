package com.yourname.radaraddon.munition.runtime.net;

import com.yourname.radaraddon.munition.runtime.MunitionProfileSource;
import com.yourname.radaraddon.munition.runtime.MunitionRecord;
import com.yourname.radaraddon.munition.runtime.MunitionTypes;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Immutable presentation state. Position is blocks, velocity blocks/second, quaternion XYZW. */
public record MunitionSnapshot(UUID id, long generation, int kind, int entityId, boolean virtual,
        double x, double y, double z, float vx, float vy, float vz, float qx, float qy, float qz, float qw,
        List<Integer> layout, boolean powered) {
    /** Kinds without an assembly snapshot keep an empty layout. */
    public MunitionSnapshot(UUID id, long generation, int kind, int entityId, boolean virtual,
            double x, double y, double z, float vx, float vy, float vz, float qx, float qy, float qz, float qw) {
        this(id, generation, kind, entityId, virtual, x, y, z, vx, vy, vz, qx, qy, qz, qw, List.of(),true);
    }
    public MunitionSnapshot(UUID id,long generation,int kind,int entityId,boolean virtual,
            double x,double y,double z,float vx,float vy,float vz,float qx,float qy,float qz,float qw,List<Integer> layout) {
        this(id,generation,kind,entityId,virtual,x,y,z,vx,vy,vz,qx,qy,qz,qw,layout,true);
    }
    public static boolean powered(MunitionRecord r) {
        int phase=r.state.enginePhase;
        return !r.pendingImpact && !r.waitingTerrain && r.command.throttle>0 && r.state.fuelMassKg>0
            && (phase==com.yourname.radaraddon.flight.MunitionState.ENGINE_BOOST
                || phase==com.yourname.radaraddon.flight.MunitionState.ENGINE_SUSTAIN);
    }
    public MunitionSnapshot {
        layout = layout == null ? List.of() : List.copyOf(layout);
    }
    public static MunitionSnapshot of(MunitionRecord r) {
        var s = r.state;
        return new MunitionSnapshot(r.id, r.generation, r.kind,
                r.representation == null ? -1 : r.representation.getId(), r.virtual,
                s.positionX, s.positionY, s.positionZ, (float)s.velocityX, (float)s.velocityY, (float)s.velocityZ,
                (float)s.quaternionX, (float)s.quaternionY, (float)s.quaternionZ, (float)s.quaternionW,
                layoutOf(r),powered(r));
    }
    public boolean valid() {
        double norm = (double)qx*qx + (double)qy*qy + (double)qz*qz + (double)qw*qw;
        var definition = MunitionTypes.CATALOG.byKind(kind);
        return id != null && generation > 0 && definition != null
                && Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z)
                && Float.isFinite(vx) && Float.isFinite(vy) && Float.isFinite(vz)
                && Double.isFinite(norm) && norm > 0.5 && norm < 1.5
                && legalLayout(definition.profileSource() != MunitionProfileSource.FIXED);
    }
    private boolean legalLayout(boolean required) {
        if (layout.size() > 16) return false;
        if (required && layout.isEmpty()) return false;
        for (Integer code : layout) {
            if (code == null || code < 0 || code >= 14) return false;
        }
        return true;
    }
    private static List<Integer> layoutOf(MunitionRecord record) {
        if (record.definition.profileSource() == MunitionProfileSource.FIXED
                || record.profileSeed == null || !record.profileSeed.contains("ord_layout")) return List.of();
        byte[] raw = record.profileSeed.getByteArray("ord_layout");
        if (raw.length < 1 || raw.length > 16) return List.of();
        List<Integer> codes = new ArrayList<>(raw.length);
        for (byte code : raw) codes.add(code & 0xFF);
        return List.copyOf(codes);
    }
}

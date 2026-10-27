package com.yourname.radaraddon.munition.runtime;

import com.yourname.radaraddon.flight.MunitionState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

/** Versioned, explicit fields. Unknown versions are retained by SavedData, not reinterpreted. */
public final class MunitionCodec {
    public static final int VERSION = 3;
    private MunitionCodec() {}
    public static CompoundTag save(MunitionRecord r) {
        CompoundTag t = new CompoundTag();
        t.putInt("schema", VERSION); t.putUUID("id", r.id); t.putInt("kind", r.kind);
        t.putString("munitionId",r.definition.id());
        t.putString("profile", r.profile.id); t.putInt("profileVersion", r.profile.version);
        t.putLong("generation", r.generation); t.putInt("initialAge", r.initialAge);
        t.putInt("dudTicks",r.dudTicks);
        t.put("profileSeed",r.profileSeed.copy());
        t.putBoolean("contactArmed",r.contactState.armed);
        t.putDouble("contactLayers",r.contactState.remainingLayers);
        t.putLong("contactSequence",r.contactState.sequence);
        t.putLong("contactApplied",r.contactState.appliedSequence);
        if(r.contact!=null) {
            t.putBoolean("contactPending",true);
            t.putDouble("cx0",r.contact.from().x); t.putDouble("cy0",r.contact.from().y); t.putDouble("cz0",r.contact.from().z);
            t.putDouble("cx1",r.contact.to().x); t.putDouble("cy1",r.contact.to().y); t.putDouble("cz1",r.contact.to().z);
        }
        if (r.owner != null) t.putUUID("owner", r.owner);
        if (r.impactEntity != null) t.putUUID("impactEntity",r.impactEntity);
        if (r.representation != null) r.entityData = r.representation.saveWithoutId(new CompoundTag());
        t.put("entity", r.entityData.copy());
        MunitionState s = r.state;
        t.putDouble("px", s.positionX); t.putDouble("py", s.positionY); t.putDouble("pz", s.positionZ);
        t.putDouble("vx", s.velocityX); t.putDouble("vy", s.velocityY); t.putDouble("vz", s.velocityZ);
        t.putDouble("qx", s.quaternionX); t.putDouble("qy", s.quaternionY); t.putDouble("qz", s.quaternionZ); t.putDouble("qw", s.quaternionW);
        t.putDouble("wx", s.angularVelocityX); t.putDouble("wy", s.angularVelocityY); t.putDouble("wz", s.angularVelocityZ);
        t.putDouble("elapsed", s.elapsedSeconds); t.putDouble("engineElapsed", s.engineElapsedSeconds);
        t.putDouble("fuel", s.fuelMassKg); t.putDouble("mass", s.massKg); t.putInt("phase", s.enginePhase);
        t.putInt("controlStateVersion",1);
        t.putDouble("surfaceX",s.surfaceX); t.putDouble("surfaceY",s.surfaceY); t.putDouble("surfaceZ",s.surfaceZ);
        t.putBoolean("ignition", r.command.ignitionRequested); t.putDouble("throttle", r.command.throttle);
        t.putDouble("tx",r.command.bodyTorqueX); t.putDouble("ty",r.command.bodyTorqueY); t.putDouble("tz",r.command.bodyTorqueZ);
        t.putDouble("fx",r.command.bodyForceX); t.putDouble("fy",r.command.bodyForceY); t.putDouble("fz",r.command.bodyForceZ);
        t.putBoolean("impactPending", r.pendingImpact);
        if (r.impact != null) { t.putDouble("ix", r.impact.x); t.putDouble("iy", r.impact.y); t.putDouble("iz", r.impact.z); }
        return t;
    }
    public static MunitionRecord load(CompoundTag t) {
        int schema=t.getInt("schema");
        if ((schema!=1 && schema!=2 && schema!=VERSION) || !t.hasUUID("id")) return null;
        MunitionDefinition definition;
        if(schema==1) {
            if(!t.contains("kind") || t.getInt("kind")<0 || t.getInt("kind")>1)return null;
            definition=MunitionTypes.CATALOG.byKind(t.getInt("kind"));
        } else {
            definition=MunitionTypes.CATALOG.byId(t.getString("munitionId"));
            if(definition!=null && t.contains("kind") && t.getInt("kind")!=definition.kind())return null;
        }
        if(definition==null)return null;
        if(definition.profileSource()!=MunitionProfileSource.FIXED && (schema<3 || !t.contains("profileSeed",10)))return null;
        MunitionRecord r;
        try { r=new MunitionRecord(t.getUUID("id"),definition.kind(),t.getCompound("profileSeed")); }
        catch(IllegalArgumentException invalidProfile) { return null; }
        if(schema>=3) {
            r.contactState.armed=t.getBoolean("contactArmed");
            r.contactState.remainingLayers=t.getDouble("contactLayers");
            r.contactState.sequence=t.getLong("contactSequence");
            r.contactState.appliedSequence=t.getLong("contactApplied");
            if(!r.contactState.valid())return null;
            if(t.getBoolean("contactPending")) {
                String[] fields={"cx0","cy0","cz0","cx1","cy1","cz1"};
                for(String field:fields)if(!t.contains(field) || !Double.isFinite(t.getDouble(field)))return null;
                if(!t.getBoolean("impactPending") || t.hasUUID("impactEntity") || r.contactState.sequence==0)return null;
                r.contact=new MunitionContact(new Vec3(t.getDouble("cx0"),t.getDouble("cy0"),t.getDouble("cz0")),
                    new Vec3(t.getDouble("cx1"),t.getDouble("cy1"),t.getDouble("cz1")),null);
            }
        }
        int savedProfile = t.getInt("profileVersion");
        boolean closeV1 = "radaraddon:prototype_close_missile".equals(r.profile.id)
                && r.profile.version == 2 && savedProfile == 1;
        if (!r.profile.id.equals(t.getString("profile")) || (r.profile.version != savedProfile && !closeV1)) return null;
        long generation=t.getLong("generation");
        if(generation<1 || generation==Long.MAX_VALUE)return null;
        r.generation = generation + 1;
        r.initialAge = Math.max(0, t.getInt("initialAge"));
        r.dudTicks=t.getInt("dudTicks");
        if(r.dudTicks<0 || r.dudTicks>900)return null;
        r.owner = t.hasUUID("owner") ? t.getUUID("owner") : null;
        r.impactEntity = t.hasUUID("impactEntity") ? t.getUUID("impactEntity") : null;
        r.entityData = t.getCompound("entity").copy();
        MunitionState s = r.state;
        s.positionX=t.getDouble("px"); s.positionY=t.getDouble("py"); s.positionZ=t.getDouble("pz");
        s.velocityX=t.getDouble("vx"); s.velocityY=t.getDouble("vy"); s.velocityZ=t.getDouble("vz");
        s.quaternionX=t.getDouble("qx"); s.quaternionY=t.getDouble("qy"); s.quaternionZ=t.getDouble("qz"); s.quaternionW=t.getDouble("qw");
        s.angularVelocityX=t.getDouble("wx"); s.angularVelocityY=t.getDouble("wy"); s.angularVelocityZ=t.getDouble("wz");
        s.elapsedSeconds=t.getDouble("elapsed"); s.engineElapsedSeconds=t.getDouble("engineElapsed");
        s.fuelMassKg=t.getDouble("fuel"); s.massKg=t.getDouble("mass"); s.enginePhase=t.getInt("phase");
        if(t.contains("controlStateVersion")) {
            if(t.getInt("controlStateVersion")!=1 || !t.contains("surfaceX") || !t.contains("surfaceY") || !t.contains("surfaceZ"))return null;
            s.surfaceX=t.getDouble("surfaceX"); s.surfaceY=t.getDouble("surfaceY"); s.surfaceZ=t.getDouble("surfaceZ");
        } else if(r.profile.controls.axes()!=0)return null;
        if(!r.profile.controls.accepts(s))return null;
        r.command.ignitionRequested=t.getBoolean("ignition"); r.command.throttle=t.getDouble("throttle");
        r.command.bodyTorqueX=t.getDouble("tx"); r.command.bodyTorqueY=t.getDouble("ty"); r.command.bodyTorqueZ=t.getDouble("tz");
        r.command.bodyForceX=t.getDouble("fx"); r.command.bodyForceY=t.getDouble("fy"); r.command.bodyForceZ=t.getDouble("fz");
        r.pendingImpact=t.getBoolean("impactPending");
        if (r.pendingImpact) r.impact=new Vec3(t.getDouble("ix"), t.getDouble("iy"), t.getDouble("iz"));
        r.virtual=true;
        boolean impactValid=!r.pendingImpact || (Double.isFinite(r.impact.x) && Double.isFinite(r.impact.y) && Double.isFinite(r.impact.z));
        return s.isFinite() && r.command.isFinite() && impactValid && s.fuelMassKg<=r.profile.initialFuelMassKg
            && Math.abs(s.massKg-r.profile.dryMassKg-s.fuelMassKg)<1e-8 ? r : null;
    }
}

package com.yourname.radaraddon.guidance.ir;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

/** 导引头状态 ↔ 弹体 persistentData（随实体存盘，重进存档延续）。 */
public final class IrSeekerStore {
    private static final String P="radaraddon_irs_";
    private IrSeekerStore(){}
    public static IrSeekerState load(CompoundTag t){
        IrSeekerState s=new IrSeekerState();
        if(t.contains(P+"ax")){Vec3 a=new Vec3(t.getDouble(P+"ax"),t.getDouble(P+"ay"),t.getDouble(P+"az"));if(Double.isFinite(a.lengthSqr())&&a.lengthSqr()>.25)s.axis=a.normalize();}
        s.locked=t.getBoolean(P+"lock");s.lostTicks=t.getInt(P+"lost");s.key=t.getString(P+"key");s.outcome=t.getInt(P+"out");
        s.aimDir=vec(t,"d");s.aimVel=vec(t,"v");s.aimRange=t.getDouble(P+"range");
        s.lastStep=t.contains(P+"at")?t.getLong(P+"at"):Long.MIN_VALUE;s.minDist=t.contains(P+"min")?t.getDouble(P+"min"):Double.MAX_VALUE;s.fuzeKey=t.getString(P+"fk");
        if(t.contains(P+"spx")&&t.contains(P+"spy")&&t.contains(P+"spz")){Vec3 p=new Vec3(t.getDouble(P+"spx"),t.getDouble(P+"spy"),t.getDouble(P+"spz"));if(Double.isFinite(p.lengthSqr()))s.samplePoint=p;}
        if(t.contains(P+"mpx"))s.minAt=vec(t,"mp");
        s.fuzeShip=t.getLong(P+"fsh");if(t.contains(P+"fpx"))s.fuzePrev=vec(t,"fp");if(t.contains(P+"fcx"))s.fuzeShipAt=vec(t,"fc");
        if(t.contains(P+"tpx")){s.trackPoint=vec(t,"tp");s.trackAt=t.getLong(P+"tat");}
        if(!Double.isFinite(s.aimRange)||s.aimRange<0){s.aimRange=0;s.outcome=IrSeekerStep.SEARCH;}
        if(t.contains(P+"sun_since")&&t.contains(P+"sun_at")){
            String key=t.getString(P+"sun_key");long since=t.getLong(P+"sun_since"),at=t.getLong(P+"sun_at");
            boolean captured=t.getBoolean(P+"sun_lock")&&"sun".equals(s.key)
                    &&at>=since&&at-since>=IrSeekerLogic.SUN_DWELL_TICKS;
            if(s.locked&&!key.isEmpty()&&!"sun".equals(key)&&since>=0&&at>=since
                    &&(key.equals(s.key)||captured)){
                s.sunTargetKey=key;s.sunOverlapSince=since;s.sunSampleTick=at;s.sunCaptured=captured;
            }
        }
        if("sun".equals(s.key)&&!s.sunCaptured){
            // Legacy solar TRACK/MEMORY has no proof of the new 3-second gate. Never fly its cached aim.
            s.clearSunLock();
        }
        return s;
    }
    public static void save(CompoundTag t,IrSeekerState s){
        if(s.axis!=null){t.putDouble(P+"ax",s.axis.x);t.putDouble(P+"ay",s.axis.y);t.putDouble(P+"az",s.axis.z);}
        t.putBoolean(P+"lock",s.locked);t.putInt(P+"lost",s.lostTicks);t.putString(P+"key",s.key);t.putInt(P+"out",s.outcome);
        put(t,"d",s.aimDir);put(t,"v",s.aimVel);t.putDouble(P+"range",s.aimRange);
        if(s.lastStep!=Long.MIN_VALUE)t.putLong(P+"at",s.lastStep);t.putDouble(P+"min",s.minDist);t.putString(P+"fk",s.fuzeKey);
        if(s.samplePoint!=null)put(t,"sp",s.samplePoint);else drop(t,"sp");
        if(s.minAt!=null)put(t,"mp",s.minAt);else drop(t,"mp");
        if(s.fuzeShip!=0)t.putLong(P+"fsh",s.fuzeShip);else t.remove(P+"fsh");
        if(s.fuzePrev!=null)put(t,"fp",s.fuzePrev);else drop(t,"fp");
        if(s.fuzeShipAt!=null)put(t,"fc",s.fuzeShipAt);else drop(t,"fc");
        if(s.trackPoint!=null){put(t,"tp",s.trackPoint);t.putLong(P+"tat",s.trackAt);}else{drop(t,"tp");t.remove(P+"tat");}
        if(s.sunTargetKey!=null&&!s.sunTargetKey.isEmpty()&&s.sunOverlapSince>=0&&s.sunSampleTick>=s.sunOverlapSince){
            t.putString(P+"sun_key",s.sunTargetKey);t.putLong(P+"sun_since",s.sunOverlapSince);
            t.putLong(P+"sun_at",s.sunSampleTick);t.putBoolean(P+"sun_lock",s.sunCaptured);
        }else{t.remove(P+"sun_key");t.remove(P+"sun_since");t.remove(P+"sun_at");t.remove(P+"sun_lock");}
    }
    /** IR-1: a locked seeker (TRACK or MEMORY) is an aimed round for MissileBurnout, not an aimless one. */
    public static boolean locked(CompoundTag t){return t!=null&&t.getBoolean(P+"lock");}
    private static void drop(CompoundTag t,String k){t.remove(P+k+"x");t.remove(P+k+"y");t.remove(P+k+"z");}
    private static Vec3 vec(CompoundTag t,String k){Vec3 v=new Vec3(t.getDouble(P+k+"x"),t.getDouble(P+k+"y"),t.getDouble(P+k+"z"));return Double.isFinite(v.lengthSqr())?v:Vec3.ZERO;}
    private static void put(CompoundTag t,String k,Vec3 v){Vec3 w=v==null?Vec3.ZERO:v;t.putDouble(P+k+"x",w.x);t.putDouble(P+k+"y",w.y);t.putDouble(P+k+"z",w.z);}
}

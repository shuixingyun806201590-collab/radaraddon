package com.yourname.radaraddon.campaign.soldier;

import java.util.*;

/** One-second snapshot. Selection finishes for both sides before damage or movement.
 * Never simulate a shot between two physical vehicles. Their normal drivers own that encounter. */
public final class RemoteBattle {
    public static final int FOOT=0, TANK=1, HELI=2, LIFT=3, TRUCK=4;
    public final String key;
    public final UUID owner;
    public final int type;
    public final boolean nativeBody;
    public final double x,y,z,pressure;
    public final int[] roles,kits;
    public final boolean ready;
    // An allied garrison has a side but no player owner. Never fabricate
    // a player ID for its casualty credit, spotting rights or radio orders.
    private boolean friendlyPost;
    public void friendlyPost(){friendlyPost=true;}
    private boolean allied(){return friendlyPost || owner!=null;}
    private double orderX=Double.NaN,orderZ;
    public void objective(double x,double z){orderX=x;orderZ=z;}
    public double loss;
    private java.util.function.IntPredicate available=i->true;
    private java.util.function.IntConsumer spent=i->{};
    public RemoteBattle magazines(java.util.function.IntPredicate loaded,java.util.function.IntConsumer consume){
        available=loaded;spent=consume;return this;
    }
    public Integer focus;
    public int contact(){
        return type==FOOT?Integer.parseInt(key.substring(1)):Integer.MIN_VALUE|(type<<26)|(key.hashCode()&0x03ffffff);
    }
    public int seen=-1;
    public boolean fired;
    public final Map<UUID,Double> credit=new LinkedHashMap<>();
    public RemoteBattle(String key,UUID owner,int type,boolean nativeBody,double x,double y,double z,
                        boolean ready,double pressure,int[] roles,int[] kits){
        this.key=key;this.owner=owner;this.type=type;this.nativeBody=nativeBody;
        this.x=x;this.y=y;this.z=z;this.ready=ready;this.pressure=pressure;
        this.roles=roles;this.kits=kits;
    }
    public boolean air(){return type==HELI || type==LIFT;}
    private void shoot(RemoteBattle target,double damage){
        if(!(damage>0))return;
        fired=true;target.loss+=damage;
        if(owner!=null)target.credit.merge(owner,damage,Double::sum);
    }
    public static double stress(double previous,double loss){
        return Math.min(100,Math.max(0,previous-10)+loss*1.7);
    }
    /** The same round code is stamped on the live projectile. Unknown and player rounds have no AI debit. */
    public static int armorRound(int kit){return kit==4?2:1;}
    public static double armorDamage(int round,int vehicle){
        if(vehicle!=TANK && vehicle!=TRUCK)return 0;
        return (round==2?42:round==1?30:0)*(vehicle==TANK?.80:1);
    }
    private static int category(RemoteBattle unit){return unit.air()?2:unit.type==FOOT?0:1;}
    private void attack(RemoteBattle[] nearest,double[] distance){
        if(!ready || type==TRUCK || type==LIFT)return;
        double morale=RemoteRules.readiness(pressure);
        if(type==FOOT){
            for(int n=0;n<roles.length;n++){
                int role=roles[n],kit=kits[n];
                if(SoldierKind.antiAir(role) && nearest[2]!=null && distance[2]<=240)
                    shoot(nearest[2],15*morale);
                else if(SoldierKind.antiArmor(role)){
                    if(nearest[1]==null || distance[1]<10 || distance[1]>(kit==4?180:90) || !available.test(n))continue;
                    // One launch, one reload. Armoured units resist this attack more than trucks.
                    double damage=armorDamage(armorRound(kit),nearest[1].type)*morale;
                    shoot(nearest[1],damage);spent.accept(n);
                }
                else if(nearest[0]!=null)shoot(nearest[0],RemoteRules.strength(role,kit,distance[0])*morale);
            }
        }else{
            // One weapon budget per vehicle. Armed helicopters engage ground units,
            // transports never inherit a gun just because they share the same driver.
            double reach=type==HELI?240:155;
            if(nearest[1]!=null && distance[1]<=reach)vehicleShot(nearest[1]);
            else if(nearest[0]!=null && distance[0]<=reach)vehicleShot(nearest[0]);
        }
    }
    private java.util.function.Predicate<RemoteBattle> debit;
    public RemoteBattle flightStore(java.util.function.Predicate<RemoteBattle> debit){
        this.debit=debit;
        return this;
    }
    private void vehicleShot(RemoteBattle target){
        if(debit!=null && !debit.test(target))return;
        shoot(target,target.type==FOOT?(type==HELI?26:32):(type==HELI?44:38));
    }
    public static void resolve(List<RemoteBattle> units){
        resolve(units,(observer,target)->{});
    }
    public static void resolve(List<RemoteBattle> units,java.util.function.BiConsumer<RemoteBattle,RemoteBattle> witness){
        resolve(units,witness,(a,b)->false);
    }
    public static void resolve(List<RemoteBattle> units,
                               java.util.function.BiConsumer<RemoteBattle,RemoteBattle> witness,
                               java.util.function.BiPredicate<RemoteBattle,RemoteBattle> blocked){
        boolean allies=false,enemies=false;
        for(var unit:units)if(unit.allied())allies=true;else enemies=true;
        if(!allies || !enemies)return;
        RemoteBattle[] nearest=new RemoteBattle[3];
        double[] distance=new double[3];
        for(var unit:units){
            // Inactive autonomous posts are still candidates, but have no
            // player to report to and no volley to resolve on this second.
            if(!unit.ready && unit.owner==null)continue;
            Arrays.fill(nearest,null);Arrays.fill(distance,Double.POSITIVE_INFINITY);
            double sight=unit.type==FOOT?192:250,closestSight=Double.POSITIVE_INFINITY;
            RemoteBattle marked=null;
            double markedGap=0;
            RemoteBattle preferred=null;
            double offset=32*32;
            double reach=unit.type==HELI?240:155;
            for(int j=0;j<units.size();j++){
                var candidate=units.get(j);
                if(candidate.allied()==unit.allied())continue;
                double dx=unit.x-candidate.x,dz=unit.z-candidate.z;
                if(Math.abs(dx)>250 || Math.abs(dz)>250)continue;
                // Ground units can have an old terrain Y outside loaded chunks.
                double dy=unit.air() || candidate.air()?unit.y-candidate.y:0;
                double gap=Math.sqrt(dx*dx+dy*dy+dz*dz);
                if(gap>250 || blocked.test(unit,candidate))continue;
                if(unit.focus!=null && !(unit.nativeBody && candidate.nativeBody) && unit.focus==candidate.contact()){
                    marked=candidate;markedGap=gap;
                }
                int index=category(candidate);
                if(!(unit.nativeBody && candidate.nativeBody) && gap<=250 && gap<distance[index]){nearest[index]=candidate;distance[index]=gap;}
                if(unit.owner!=null && !unit.air() && gap<=sight){
                    witness.accept(unit,candidate);
                    if(gap<closestSight){unit.seen=j;closestSight=gap;}
                }
                // An order names a ground point, never a target UUID. Once it moves away,
                // the old radio contact cannot continue tracking it.
                if(unit.ready && (unit.type==TANK || unit.type==HELI) && !candidate.air()
                        && !(unit.nativeBody && candidate.nativeBody) && gap<=reach && Double.isFinite(unit.orderX)){
                    double x=unit.orderX-candidate.x,z=unit.orderZ-candidate.z;
                    double d=x*x+z*z;
                    if(d<offset){offset=d;preferred=candidate;}
                }
            }
            if(marked!=null){
                int slot=category(marked);nearest[slot]=marked;distance[slot]=markedGap;
                if(unit.ready && unit.type==TANK && !marked.air() && markedGap<=reach)preferred=marked;
            }
            if(preferred==null)unit.attack(nearest,distance);
            else unit.vehicleShot(preferred);
        }
    }
}

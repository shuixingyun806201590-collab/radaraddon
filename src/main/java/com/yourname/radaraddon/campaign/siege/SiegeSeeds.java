package com.yourname.radaraddon.campaign.siege;

import com.yourname.radaraddon.campaign.city.CityPlan;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Objectives and bases are selected together from the same connected component. */
public final class SiegeSeeds {
    public static final int MIN_HOUSES = 8;
    private static final int GAP=5, HQ=SiegeLayout.BASE_RADIUS;
    private SiegeSeeds() {}

    /** Plan-only preview for the offline city exporter. */
    public static List<SiegeZone> of(CityPlan plan) {
        SiegeTerrain terrain=(x,z)->{
            long k=CityPlan.cell(x,z);
            if(plan.haven.contains(k) || plan.bridge.contains(k) || plan.harbour.contains(k)
                    || plan.portWater.contains(k) || plan.dock.contains(k))return Integer.MIN_VALUE;
            return plan.street.getOrDefault(k,plan.footprint.contains(k)?plan.squareLevel:Integer.MIN_VALUE);
        };
        var result=layout(terrain,plan.cx,plan.cz,plan.radius,0);
        return result==null?List.of():result.zones;
    }

    public static SiegeLayout layout(SiegeTerrain ground,int cx,int cz,int r,double angle){
        return layout(ground,cx,cz,r,angle,r,List.of(),null,null,0);
    }

    /** The approach is a preference. It never supplies a coordinate if the survey fails. */
    public static SiegeLayout layout(SiegeTerrain ground,int cx,int cz,int r,double angle,double approachDistance,
                                     List<SiegeZone> saved,SiegeZone blue,SiegeZone red,int savedCount){
        if(r<=0)return null;
        SiegeLand land=new SiegeLand(ground,cx,cz,r);
        if(land.count<5)return null;
        int area=land.count*land.step*land.step;
        int first=savedCount>0?savedCount:area>=72000?5:area>=50000?4:3;
        if(savedCount==0 && saved.size()>=3 && saved.size()<=5)first=saved.size();
        double ax=Math.cos(angle),az=Math.sin(angle);
        for(int n=first;n>=3;n--){
            int mid=n/2,cr=radius(n,mid),outer=radius(n,0);
            List<SiegeZone> zones=verified(ground,land,saved,n);
            SiegeZone centre=zones.isEmpty()?centre(ground,land,cr):zones.get(mid);
            if(centre==null)continue;
            List<SiegeZone> fixed=zones.isEmpty()?List.of(centre):zones;
            // If formerly valid objectives now leave no dry base, make a fresh joint selection.
            for(int pass=0;pass<2;pass++){
                if(pass==1){
                    if(zones.isEmpty() && blue==null && red==null)break;
                    zones=List.of(); fixed=List.of(centre);
                }
                SiegeZone home=base(ground,land,pass==0?blue:null,fixed,n,null,
                        cx+ax*approachDistance,cz+az*approachDistance,ax,az);
                if(home==null)continue;
                SiegeZone away=base(ground,land,pass==0?red:null,fixed,n,home,0,0,ax,az);
                if(away==null)continue;
                if(zones.isEmpty())zones=spread(ground,land,n,centre,home,away,cr,outer);
                if(zones.size()==n && land.majority(ground,zones))return new SiegeLayout(zones,home,away,land);
            }
        }
        return null;
    }

    private static List<SiegeZone> verified(SiegeTerrain ground,SiegeLand land,List<SiegeZone> saved,int n){
        if(saved.size()!=n || saved.get(n/2).kind!=SiegeZone.SQUARE)return List.of();
        List<SiegeZone> out=new ArrayList<>(n);
        for(int i=0;i<n;i++){
            SiegeZone a=saved.get(i);
            if(!land.supports(ground,a.x,a.z,radius(n,i)))return List.of();
            for(int j=0;j<i;j++)if(distance(a.x,a.z,saved.get(j))<=radius(n,i)+radius(n,j)+GAP)return List.of();
            out.add(new SiegeZone(a.kind,label(n,i),a.x,a.z,ground.height(a.x,a.z)));
        }
        return out;
    }

    private static String label(int n,int i){
        return Character.toString((n==3?"ACE":"ABCDE").charAt(i));
    }

    private static SiegeZone centre(SiegeTerrain ground,SiegeLand land,int r){
        double best=Double.MAX_VALUE;
        int pick=-1;
        for(int k=0;k<land.count;k++){
            int i=land.sites[k], x=land.x(i),z=land.z(i);
            double cost=Math.hypot(x-land.cx,z-land.cz)-land.rank[i]*5;
            if(cost<best && land.coverage(x,z,r)>=.62 && SiegeLand.stable(ground,x,z,land.grade[i])){
                best=cost;pick=i;
            }
        }
        if(pick<0)return null;
        SiegeZone chosen=land.zone(pick,SiegeZone.SQUARE,"C");
        // A narrow avenue or plaza may lie between lattice nodes.
        int px=chosen.x,pz=chosen.z;
        for(int x=px-land.step;x<=px+land.step;x++)
            for(int z=pz-land.step;z<=pz+land.step;z++){
                double cost=Math.hypot(x-land.cx,z-land.cz)-ground.priority(x,z)*5;
                if(cost<best && land.supports(ground,x,z,r)){
                    best=cost;
                    chosen=new SiegeZone(SiegeZone.SQUARE,"C",x,z,ground.height(x,z));
                }
            }
        return chosen;
    }

    private static double distance(int x,int z,SiegeZone a){return Math.hypot((double)x-a.x,(double)z-a.z);}

    private static boolean clear(int x,int z,List<SiegeZone> fixed,int n,SiegeZone home){
        if(home!=null && distance(x,z,home)<=2*HQ+GAP)return false;
        for(int j=0;j<fixed.size();j++){
            int r=radius(n,fixed.size()==1?n/2:j);
            if(distance(x,z,fixed.get(j))<=HQ+r+GAP)return false;
        }
        return true;
    }

    private static SiegeZone base(SiegeTerrain ground,SiegeLand land,SiegeZone saved,List<SiegeZone> fixed,int n,
                                  SiegeZone home,double tx,double tz,double ax,double az){
        if(saved!=null && clear(saved.x,saved.z,fixed,n,home) && land.supports(ground,saved.x,saved.z,16))
            return new SiegeZone(SiegeZone.HOME,"",saved.x,saved.z,ground.height(saved.x,saved.z));
        double best=Double.NEGATIVE_INFINITY;
        int pick=-1;
        for(int k=0;k<land.count;k++){
            int i=land.sites[k],x=land.x(i),z=land.z(i);
            double score=home==null?-Math.hypot(x-tx,z-tz)
                    :distance(x,z,home)-.35*((x-land.cx)*ax+(z-land.cz)*az);
            score+=land.rank[i]*2;
            if(score>best && clear(x,z,fixed,n,home) && land.coverage(x,z,16)>=.62
                    && SiegeLand.stable(ground,x,z,land.grade[i])){
                pick=i;best=score;
            }
        }
        return pick<0?null:land.zone(pick,SiegeZone.HOME,"");
    }

    /** Farthest free clearance, with a modest preference for open streets in a different district. */
    private static List<SiegeZone> spread(SiegeTerrain ground,SiegeLand land,int n,SiegeZone centre,
                                          SiegeZone home,SiegeZone away,int cr,int r){
        List<SiegeZone> out=new ArrayList<>(n);
        for(int j=0;j<n-1;j++){
            double best=Double.NEGATIVE_INFINITY;
            int pick=-1;
            for(int k=0;k<land.count;k++){
                int i=land.sites[k],x=land.x(i),z=land.z(i);
                double gap=Math.min(distance(x,z,centre)-cr,Math.min(distance(x,z,home),distance(x,z,away))-HQ);
                if(gap<=r+GAP)continue;
                double spread=1;
                for(SiegeZone other:out){
                    gap=Math.min(gap,distance(x,z,other)-r);
                    double dot=(x-centre.x)*(other.x-centre.x)+(z-centre.z)*(other.z-centre.z);
                    spread=Math.min(spread,1-dot/(distance(x,z,centre)*distance(other.x,other.z,centre)));
                }
                double score=gap+land.rank[i]*4+spread*r;
                if(gap<=r+GAP || score<=best || land.coverage(x,z,r)<.62)continue;
                if(SiegeLand.stable(ground,x,z,land.grade[i])){pick=i;best=score;}
            }
            if(pick<0)return List.of();
            out.add(land.zone(pick,SiegeZone.HOME,""));
        }
        // The commander indexes the first and last approaches from the two bases.
        out.sort(java.util.Comparator.comparingDouble(a->distance(a.x,a.z,home)-distance(a.x,a.z,away)));
        out.add(n/2,centre);
        for(int i=0;i<n;i++){
            SiegeZone a=out.get(i);
            out.set(i,new SiegeZone(a.kind,label(n,i),a.x,a.z,a.level));
        }
        return out;
    }

    static int radius(int count,int i) {
        return count<=3?24:i==count/2?30:26;
    }

    /** 0 north (-z), 1 east (+x), 2 south (+z), 3 west (-x). */
    static int quarter(int dx, int dz) {
        if (Math.abs(dz) >= Math.abs(dx)) return dz < 0 ? 0 : 2;
        return dx > 0 ? 1 : 3;
    }

    public static Set<Long> cityCells(CityPlan plan) {
        return disc(plan.cx,plan.cz,plan.radius);
    }

    public static Set<Long> disc(int cx, int cz, int r) {
        Set<Long> out = new HashSet<>();
        for (int x = cx - r; x <= cx + r; x++)
            for (int z = cz - r; z <= cz + r; z++)
                if (Math.hypot(x - cx, z - cz) <= r) out.add(CityPlan.cell(x, z));
        return out;
    }

    /** Seeds as saved ({@code siegeSeeds}): kind, letter index (-1 none), x, z, level per seed. */
    public static int[] pack(List<SiegeZone> seeds) {
        int[] o = new int[seeds.size() * 5];
        for (int i = 0; i < seeds.size(); i++) {
            SiegeZone s = seeds.get(i);
            o[5 * i] = s.kind;
            o[5 * i + 1] = s.letter.isEmpty() ? -1 : s.letter.charAt(0) - 'A';
            o[5 * i + 2] = s.x;
            o[5 * i + 3] = s.z;
            o[5 * i + 4] = s.level;
        }
        return o;
    }

    /** The saved seeds back; empty when the array does not fit (wrong length, unknown kind). */
    public static List<SiegeZone> unpack(int[] o) {
        List<SiegeZone> out = new ArrayList<>();
        if (o == null || o.length == 0 || o.length % 5 != 0) return out;
        for (int i = 0; i < o.length; i += 5) {
            if (o[i] < 0 || o[i] >= SiegeZone.RADIUS.length || o[i + 1] > 4) return new ArrayList<>();
            out.add(new SiegeZone(o[i], o[i + 1] < 0 ? "" : String.valueOf((char) ('A' + o[i + 1])), o[i + 2], o[i + 3], o[i + 4]));
        }
        return out;
    }

}

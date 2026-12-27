package field92probe;

import static field92probe.Stage.*;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import com.yourname.radaraddon.campaign.front.FrontPressure;
import com.yourname.radaraddon.campaign.front.FrontRoster;
import com.yourname.radaraddon.campaign.soldier.*;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Two native five-man sections, twelve relief troops and two runners. No position writes after spawning. */
final class FrontCompany {
    private static final FrontPlatoon UNIT=new FrontPlatoon(false,61227L,new FrontPressure(50),new FrontRoster());
    private static final Random RNG=new Random(61227L);
    private static final int[] posts={9,12,15,18,21, 40,43,46,49,52,
            -2,4,26,32,36,56,61,66,71,75, -71,-63,-56,-49};
    private static final int N=posts.length;
    private static final Vec3[] origins=new Vec3[N];
    private static final Vec3[] last=new Vec3[N];
    private static final double[] route=new double[N],far=new double[N];
    private static final boolean[] crossed=new boolean[N];
    private static final Vec3[] sight=new Vec3[N];
    private static int shots,hits;
    static boolean posted;

    static void tick(ServerLevel l,int t,int rec){
        if(!Board.enabled || t<16)return;
        long now=l.getGameTime();
        if(!posted){
            UNIT.update(now,now,N);
            for(int i=0;i<N;i++){
                int x=posts[i], z=i<5?20:i<10?22:Front.axis(x)+1;
                BlockPos p=at(x,z,i<10?Y:Y-1);
                if(!UNIT.spawn(l,i,p,p,180,List.of()))throw new IllegalStateException("infantry slot "+i);
                Mob mob=UNIT.at(i);
                mob.setPersistenceRequired();
                mob.setInvulnerable(true);
            }
            posted=true;
            if(UNIT.at(0).squad()==UNIT.at(5).squad())throw new IllegalStateException("two sections required");
            metric("alphaSquadId",UNIT.at(0).squad());
            metric("bravoSquadId",UNIT.at(5).squad());
            Board.note("native FrontPlatoon "+UNIT.count()+"; alpha "+UNIT.at(0).squad()+" bravo "+UNIT.at(5).squad());
        }
        if(t%5==0)UNIT.update(now,now,N);
        if(rec<0 || rec>Board.LENGTH || Board.mode>2)return;
        for(int i=0;i<N;i++){
            SoldierMob soldier=UNIT.at(i);
            Mob m=soldier;
            if(m==null || !m.isAlive())continue;
            if(origins[i]==null)origins[i]=last[i]=m.position();
            if(rec%5==0) {
                Vec3 p=m.position();
                route[i]+=Math.hypot(p.x-last[i].x,p.z-last[i].z);
                far[i]=Math.max(far[i],Math.hypot(p.x-origins[i].x,p.z-origins[i].z));
                last[i]=p;
            }
            int x=posts[i];
            int go=(i<5?172:200)+(i%5)*3;
            int lane=Front.axis(x);
            if(i<10 && rec>=go && !crossed[i]){
                if(m.getZ()-Z<lane+3.6)crossed[i]=true;
                if(!crossed[i] && (rec-go)%14==0){
                    // Short, loaded legs allow the same FrontMarch path budget as in campaign play.
                    List<BlockPos> legs=new ArrayList<>(4);
                    if(m.getZ()-Z>16)legs.add(at(x,14,Y));
                    if(m.getZ()-Z>10)legs.add(at(x,8,Y));
                    if(m.getZ()-Z>6)legs.add(at(x,5,Y));
                    legs.add(at(x,lane+1,Y-1));
                    UNIT.step(soldier,legs,now);
                }
            }
            if(i>=10 || (crossed[i] && rec>(i<5?305:324))){
                // Stagger section moves. One half fires while the other bounds along the trench.
                int phase=rec+i*19;
                if(phase%66==0 || i>=10 && rec==i-10){
                    int dir=((phase/66)&1)==0?1:-1;
                    int nx=x+dir*(i<10?2:i==19?1:2);
                    if(i>=5 && i<10)nx=x+(dir>0?4:0);
                    if(nx>Front.END || nx<Front.WEST || nx<Front.EAST && nx>Front.GAP)nx=x;
                    int nz=Front.axis(nx);
                    if(i==12 || i==18)nz=dir<0?Front.rear(nx):nz;
                    UNIT.step(soldier,List.of(at(nx,nz,nz< -4?Y-2:Y-1)),now);
                }
            }
            boolean advancing=i<10 && rec>=go && !crossed[i];
            if(!advancing && !UNIT.marching(soldier)){
                // Shoulder the rifle or drop below the parapet, out of phase between neighbours.
                int phase=Math.floorMod(rec+i*41,102);
                boolean low=phase>=66 && !(i==2 && rec>=230 && rec<=305);
                soldier.setSoldierPose(low?SoldierPose.CROUCH:SoldierPose.AIM);
                face(m,sight[i]);
            }else sight[i]=null;
        }
        int firing=-1;
        if(rec%3==1){
            int first=Math.floorMod(rec/3*7,N);
            if(rec>=255 && rec<300 && rec%9==4)first=2;
            for(int k=0;k<N;k++){
                int index=(first+k)%N;
                if(index<10 && !crossed[index])continue;
                var person=UNIT.at(index);
                if(person==null || UNIT.marching(person) || person.pose()!=SoldierPose.AIM)continue;
                if(shoot(l,rec,person,index)){firing=index;break;}
            }
        }
        for(int i=0;i<N;i++)if(UNIT.at(i)!=null)FrontPose.record(i,rec,UNIT.at(i),firing==i);
        // Capture the whole formation after this tick's movement and aim decisions.
        // Stage.finish() takes the same lock, so neither file can end on a partial row of troops.
        if(rec%5==0)synchronized(Stage.class){
            if(Board.mode<=2)for(int i=0;i<N;i++){
                Mob m=UNIT.at(i);
                if(m==null || !m.isAlive())continue;
                String group=i<5?"alpha":i<10?"bravo":"reserve";
                Stage.soldier(rec,group,m);
                FrontPose.heading(rec,group,m);
            }
        }
        if(rec%40==0){
            int n=0;
            double walk=0,one=0,two=0;
            for(int i=0;i<N;i++){
                if(far[i]>1.6)n++;
                walk+=route[i];
                if(i<5)one+=far[i];
                else if(i<10)two+=far[i];
            }
            metric("movers",n);
            metric("infantry",UNIT.count());
            metric("infantryRoute",walk);
            metric("alphaMeanMaxXZ",one/5);
            metric("bravoMeanMaxXZ",two/5);
            metric("infantryShots",shots);metric("infantryHits",hits);
            if(rec%200==0)Board.note("front r="+rec+" moving="+n+" alpha="+one/5+" bravo="+two/5+" hitscan="+shots+"/"+hits);
        }
    }

    // Retain the last accepted sight line while at the firing step. Keep headings continuous across -Z.
    private static void face(Mob mob,Vec3 ray){
        float yaw=ray==null?180f:180f+(float)Math.toDegrees(Math.atan2(ray.x,-ray.z));
        float pitch=ray==null?1.2f:(float)Math.toDegrees(Math.atan2(-ray.y,Math.hypot(ray.x,ray.z)));
        mob.setYRot(yaw);
        mob.setYHeadRot(yaw);
        mob.yBodyRot=yaw;
        mob.setXRot(pitch);
    }

    /** Campaign rifle scatter and native terrain/VS hitscan. Only downrange terrain impacts count. */
    private static boolean shoot(ServerLevel l,int rec,SoldierMob person,int index){
        Mob mob=person;
        Vec3 muzzle=mob.getEyePosition().add(0,-.11,-.69);
        int kind=person.kind();
        Vec3 target=new Vec3(muzzle.x+RNG.nextDouble()*4-2,Y-.45,Z-31);
        double sigma=SoldierShot.sigma(kind,false,muzzle.distanceTo(target),45);
        double[] dir=SoldierShot.scatter(new double[]{muzzle.x,muzzle.y,muzzle.z},
                new double[]{target.x,target.y,target.z},sigma,RNG);
        Vec3 axis=new Vec3(dir[0],dir[1],dir[2]);
        Vec3 end=muzzle.add(axis.scale(Math.min(58,SoldierKind.RANGE[kind])));
        var hit=WorldShipRayClip.clip(l,muzzle,end,0L);
        if(hit==null || !hit.miss() && hit.shipId()>0L)return false;
        boolean contact=!hit.miss() && hit.location()!=null;
        Vec3 at=contact?hit.location():end;
        if(at.distanceToSqr(muzzle)<16 || UNIT.friendInLine(person,muzzle,at))return false;
        sight[index]=axis;
        face(mob,axis);
        person.fired();
        SoldierFx.shot(l,muzzle,axis,at,contact);
        l.playSound(null,muzzle.x,muzzle.y,muzzle.z,MianbaosModernwarfareModSounds.MUSKET_FIRE.get(),
                SoundSource.HOSTILE,1.25f,kind==SoldierKind.LMG?1.04f:1.21f);
        String id="proj_"+UUID.randomUUID();
        String proof="SoldierShot hitscan shooter="+mob.getUUID()+" squad="+person.squad();
        Stage.event(rec,"PROJECTILE_SPAWN","infantry",0,id,muzzle,at.subtract(muzzle),proof);
        shots++;
        if(contact){
            Stage.event(rec,"PROJECTILE_HIT","infantry",0,id,at,Vec3.ZERO,proof+" clip="+hit.kind());
            hits++;
        }
        return true;
    }
}

package field92probe;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import com.yourname.radaraddon.campaign.front.FrontEdge;
import com.yourname.radaraddon.campaign.front.FrontSector;
import com.yourname.radaraddon.campaign.soldier.FriendlySoldier;
import com.yourname.radaraddon.campaign.soldier.SoldierMob;
import java.util.Arrays;
import java.util.ArrayDeque;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.PlayLevelSoundEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/** Read-only taps on the two native platoons. Fixed slot count, no entity searches, no synthetic fire. */
public final class LineUnits {
    private static final int N = FrontSector.SLOTS, SQUADS = N/5;
    private static final LineUnits EVENTS = new LineUnits();
    private static final ArrayDeque<String> pending = new ArrayDeque<>();
    private static final LineMember[] posts = new LineMember[2*N];
    private static final int[] base = new int[2], firing = new int[2], damage = new int[2];
    private static final int[] alive = new int[2], nearest = new int[2], close = new int[2*SQUADS];
    private static EntityDataAccessor<Byte> fired;
    private static ServerLevel world;
    private static int first, last;
    private LineUnits() {}

    @SuppressWarnings("unchecked")
    static void start(ServerLevel level, FrontSector area) {
        // The same vanilla counter SoldierMob.fired() increments. Look up once before the battle.
        try {
            var field = SoldierMob.class.getDeclaredField("DATA_FIRE");
            if (!field.trySetAccessible()) throw new IllegalStateException("Cannot observe shot counters");
            fired = (EntityDataAccessor<Byte>)field.get(null);
        } catch (ReflectiveOperationException ex) { throw new IllegalStateException("Soldier fire data",ex); }
        world = level;
        first = area.from();
        last = area.to()-1;
        for (int i=0;i<2;i++) {
            // FrontPlatoon assigns fourteen contiguous five-person squads per side of this specific sector.
            int side = i==0 ? -1 : 1;
            base[i] = 100000 + (int)Math.floorMod(FrontEdge.mix(area.key() ^ side),100000000L)*16;
            V3.note("LINE_SQUADS " + side + " " + base[i] + " " + SQUADS);
        }
        MinecraftForge.EVENT_BUS.register(EVENTS);
    }

    static void close() {
        if (world == null) return;
        MinecraftForge.EVENT_BUS.unregister(EVENTS);
        world = null;
        Arrays.fill(posts,null);
        pending.clear();
    }

    // V3 stamps the tick in ServerTick.END, after these callbacks. Publish them against that same sample.
    private static void recordEvent(String row) {
        if (pending.size() >= 1024) throw new IllegalStateException("Infantry event budget exhausted");
        pending.addLast(row);
    }

    private static String xyz(Vec3 p) { return p.x+" "+p.y+" "+p.z; }
    private static int counter(Entity e) { return Byte.toUnsignedInt(e.getEntityData().get(fired)); }
    private static int slot(SoldierMob s) {
        int team = s instanceof FriendlySoldier ? 0 : 1;
        int group = s.squad()-base[team];
        return group<0 || group>=SQUADS || s.member()<0 || s.member()>=5 ? -1 : team*N + group*5 + s.member();
    }
    private static LineMember member(Entity entity) {
        if (!(entity instanceof SoldierMob s)) return null;
        int key = slot(s);
        LineMember m = key<0 ? null : posts[key];
        return m!=null && m.body==entity ? m : null;
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public void joined(EntityJoinLevelEvent event) {
        if (event.getLevel()!=world) return;
        Entity entity = event.getEntity();
        if (entity instanceof SoldierMob s && s.onFront()) {
            int i = slot(s);
            if (i<0) return;
            posts[i] = new LineMember(s,i/N,counter(entity));
            recordEvent("INF_JOIN "+posts[i].source+" "+s.member()+" "+entity.getId()+" "+xyz(entity.position()));
        } else if (entity instanceof Projectile projectile) {
            LineMember m = member(projectile.getOwner());
            if (m!=null) recordEvent("INF_PROJECTILE "+m.source+" "+entity.getUUID()+" "
                    +BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType())+" "+xyz(entity.position())+" "
                    +xyz(entity.getDeltaMovement()));
        }
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public void muzzle(PlayLevelSoundEvent.AtPosition event) {
        if (event.getLevel()!=world || event.getSound()==null
                || event.getSound().value()!=MianbaosModernwarfareModSounds.MUSKET_FIRE.get()) return;
        // SoldierFire and SoldierMusket both emit the sound at the actual barrel. Do not guess attribution
        // for two adjacent, same-tick shooters, and never count the sound as an extra round.
        Vec3 pos = event.getPosition();
        LineMember unique = null;
        for (LineMember m : posts) {
            if (m==null || m.body.distanceToSqr(pos)>10 || m.body.getEyePosition().distanceToSqr(pos)>2.25
                    || counter(m.body)==m.lastMuzzle) continue;
            if (unique!=null) return;
            unique=m;
        }
        if (unique!=null) {
            unique.lastMuzzle = counter(unique.body);
            recordEvent("INF_MUZZLE "+unique.source+" "+xyz(pos));
        }
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public void damage(LivingDamageEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level()!=world || !(event.getAmount()>0)) return;
        LineMember m = member(event.getSource().getEntity());
        if (m==null && event.getSource().getDirectEntity() instanceof Projectile p) m=member(p.getOwner());
        if (m==null) return;
        // The native SoldierBurst may aggregate several rounds into a single damage event.
        damage[m.team]++;
        recordEvent("INF_HIT "+m.source+" "+victim.getUUID()+" "+event.getAmount()+" "
                +xyz(victim.position())+" "+event.getSource().getMsgId());
    }

    static boolean sample(int elapsed, int rec, boolean rolling) {
        while (!pending.isEmpty()) V3.note(pending.removeFirst());
        boolean record = Math.floorMod(rec>=0 ? rec : elapsed,5)==0;
        if (record) {
            Arrays.fill(alive,0);
            Arrays.fill(nearest,Integer.MAX_VALUE);
            Arrays.fill(close,0);
        }
        for (int i=0; i<posts.length; i++) {
            LineMember m=posts[i];
            if (m==null) continue;
            LivingEntity b=m.body;
            int now=counter(b), delta=(now-m.counter)&255;
            if (delta!=0) {
                firing[m.team]+=delta;
                V3.note("INF_FIRE "+m.source+" "+delta+" "+xyz(b.position())+" "+b.getYRot()+" "+b.getXRot());
                m.counter=now;
            }
            m.lastMuzzle=now;
            if (b.isRemoved() || !b.isAlive()) { posts[i]=null; continue; }
            if (!record) continue;
            int x=Math.max(first,Math.min(last,b.getBlockX()));
            int distance = m.side * (b.getBlockZ()-Line.z(x,m.side));
            alive[m.team]++;
            nearest[m.team]=Math.min(nearest[m.team],distance);
            if (distance<=95 && m.side*(m.spawnZ-b.getZ())>=100) close[i/5]++;
            V3.note("INF "+m.identity+" "+m.soldier.kind()+" "+m.soldier.kit()+" "+m.soldier.pose()+" "
                    +xyz(b.position())+" "+b.getYRot()+" "+b.getXRot()+" "+b.yBodyRot+" "+b.yHeadRot
                    +" "+b.getHealth()+" "+now);
        }
        if (!record) return false;
        int us=0, them=0;
        for (int i=0; i<SQUADS; i++) {
            us=Math.max(us,close[i]);
            them=Math.max(them,close[i+SQUADS]);
        }
        boolean go=!rolling && us>=3 && them>=3;
        if (go || (rec>=0 ? rec : elapsed)%100==0) {
            String summary=(go?"LINE_READY":"LINE_COUNTS")+" alive="+alive[0]+","+alive[1]
                    +" nearest="+nearest[0]+","+nearest[1]+" membersAt95="+us+","+them
                    +" shots="+firing[0]+","+firing[1]+" damageEvents="+damage[0]+","+damage[1];
            V3.note(summary);
            V3.report(summary);
        }
        return go;
    }
}

final class LineMember {
    final SoldierMob soldier;
    final LivingEntity body;
    final int team,side;
    final double spawnZ;
    final String source,identity;
    int counter,lastMuzzle;

    LineMember(SoldierMob s,int index,int shots) {
        soldier = s;
        body = s;
        team = index;
        side = index==0 ? -1 : 1;
        spawnZ = body.getZ();
        source = side+" "+s.squad()+" "+body.getUUID();
        identity = side+" "+s.squad()+" "+s.member()+" "+body.getUUID()+" "+body.getId();
        counter = lastMuzzle = shots;
    }
}

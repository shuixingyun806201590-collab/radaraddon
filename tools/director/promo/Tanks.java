package field92probe;

import com.yourname.radaraddon.ai.ground.GroundDriveIntent;
import com.yourname.radaraddon.ai.ground.GroundPilots;
import com.yourname.radaraddon.ai.ground.body.GiantTurret;
import com.yourname.radaraddon.ai.ground.body.GroundTankBuild;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.ai.ground.guards.GroundGuardCombat;
import com.yourname.radaraddon.ai.ground.gun.GroundGunHold;
import com.yourname.radaraddon.ai.ground.gun.GroundGunSpec;
import com.yourname.radaraddon.ai.ground.gun.GroundGunnery;
import com.yourname.radaraddon.ai.ground.gun.GroundTurretMount;
import com.yourname.radaraddon.arena.TaovAiBridge;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;

import java.util.Locale;

/** Private field exercise. Two TAOV hulls, CBC mounts and their ordinary wheel controllers. */
final class Tanks {
    // World lanes run in opposite directions. N90M advances alongside the S50 to its east.
    private static final Tanks GIANT = new Tanks("n1000", -22, 65, -2, 44);
    private static final Tanks GUARD = new Tanks("n90m", -26, -65, -40, 44);
    private static final ThreadLocal<Tanks> FIRING = new ThreadLocal<>();
    static {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false,
                EntityJoinLevelEvent.class, Tanks::joined);
    }
    private static void joined(EntityJoinLevelEvent event) {
        Tanks source = FIRING.get();
        if (source != null && !event.loadedFromDisk() && event.getLevel() instanceof ServerLevel
                && event.getEntity() instanceof AbstractBigCannonProjectile)
            source.added = event.getEntity();
    }
    private final String model;
    private final int dx, dz, sign, impactX, distance;
    private final boolean giant;
    private GroundTankBuild build;
    private GroundTurretMount gun;
    private GroundGunnery control;
    private Entity added;
    private GunRound round;
    private final int[] cues;
    private final double[] bearing = new double[1200], elevation = new double[1200];
    private int next, latest = -1, fired = -100, hits, runs;
    private BlockEntity mount;
    private long id;
    private boolean disabled, parked;
    private int readyAt;
    private double startZ = Double.NaN;

    private Tanks(String model, int dx, int dz, int impactX, int distance) {
        this.model = model;
        this.dx = dx;
        this.dz = dz;
        this.sign = -Integer.signum(dz);
        this.impactX = impactX;
        this.distance = distance;
        this.giant = "n1000".equals(model);
        this.cues = giant ? new int[]{405,580,831} : new int[]{480,665,883};
    }

    static boolean ready() { return GIANT.readyAt > 0 && GUARD.readyAt > 0; }

    static void tick(MinecraftServer server, int t, int rec) {
        if (!Board.enabled || t < 1) return;
        var world = server.overworld();
        if (t == 1) {
            GIANT.breastwork(world);
            GUARD.breastwork(world);
        }
        GIANT.run(world, t, rec);
        // Stagger both pool allocations and large assembly steps.
        if (t >= 24) GUARD.run(world, t, rec);
    }

    private void run(ServerLevel world, int t, int rec) {
        if (build == null) {
            int x = Stage.X + dx, z = Stage.Z + dz;
            if (!world.hasChunkAt(new BlockPos(x, Stage.Y, z))) {
                if (t > 440) throw new IllegalStateException(model + " approach not loaded");
                return;
            }
            int y = Stage.Y;
            // Separate real fire lanes. Each mount aims at the protected earthwork on its opponent's flank.
            build = GroundTankSpawner.request(world, model, new Vec3(x+.5, y, z+.5), sign > 0 ? 0 : 180);
            if (build == null) throw new IllegalStateException("TAOV request rejected for " + model);
            Board.note(model + " requested " + x + "," + y + "," + z
                    + " forwardZ=" + sign + " flank=" + targetX() + "," + targetZ());
            return;
        }
        if (!GroundTankSpawner.done(build)) {
            if (t > 850) throw new IllegalStateException(model + " assembly timeout");
            return;
        }
        if (!GroundTankSpawner.ok(build))
            throw new IllegalStateException(model + " " + GroundTankSpawner.result(build));
        if (gun == null) {
            id = GroundTankSpawner.shipId(build);
            gun = new GroundTurretMount(world, id, GroundTankSpawner.telYard(build), giant ? 12 : 24).crewOwned();
            gun.guardMount(giant, false);
            double floor = giant ? -10 : -5;
            // The ship rotates in world space. Keep its blueprint bore (+X for N1000, -X for N90M).
            var spec = new GroundGunSpec(giant ? 12 : 24, 6, floor, 25, new double[]{floor},
                    360, giant ? -90 : 90, 110, 8, -.05, .01, true, 200, giant ? 21 : 9, 8);
            control = new GroundGunnery(gun, spec, id).crewOwned();
            control.loadHe(true);
            Board.note(model + " " + GroundTankSpawner.result(build));
        }
        long now = world.getGameTime();
        // The general pooled() cache may still list this slot for a second after spawn.
        if (readyAt > 0 && t % 40 == 0 && TaovAiBridge.availableNow().contains(id))
            throw new IllegalStateException(model + " returned to TAOV pool");
        var ship = VsPhysics.loadedShipById(world, id);
        if (ship == null || !(VsPhysics.shipLevel(world, ship) instanceof ServerLevel yard)) {
            if (readyAt > 0 || t > 850) throw new IllegalStateException(model + " unloaded");
            return;
        }
        var current = ExistingBlockEntities.get(yard, gun.telYard());
        if (mount != null && mount != current) throw new IllegalStateException(model + " turret identity changed");
        GroundGunHold.hold(id, now);
        if (!disabled) disabled = GroundGuardCombat.setAttackEnabled(world, id, false);
        var pos = VsPhysics.worldPos(ship);
        if (!disabled || current == null || pos == null || !gun.alive()) {
            if (readyAt > 0 || t > 850) throw new IllegalStateException(model + " incomplete " + GroundGuardCombat.status(world,id));
            return;
        }
        if (readyAt == 0) {
            mount = current;
            readyAt = t;
            Board.note(model + " ready ship=" + id + " mount=" + gun.telYard() + " parts=" + gun.turretParts().size());
        }
        // The drive controller uses radians from north. Request MC yaw above uses degrees from south.
        if (rec >= 0 && Double.isNaN(startZ)) startZ = pos.z;
        double run = Double.isNaN(startZ) ? 0 : sign * (pos.z - startZ);
        if (run >= distance - .45 || rec >= 1050 || Math.abs(pos.x - (Stage.X + dx + .5)) > 4) parked = true;
        boolean move = rec >= 0 && !parked;
        // Quick approach, rolling engagement, then press forward through the last accent.
        double speed = rec < 340 ? 1.14 : rec < 735 ? .70 : 1.18;
        GroundPilots.post(id, move ? GroundDriveIntent.heading(sign > 0 ? Math.PI : 0,
                Math.min(speed, Math.max(.6, distance - run))) : GroundDriveIntent.STOP, now);
        if (round != null && round.tick(rec)) {
            if (round.hit()) hits++;
            round = null;
        }
        double replay = Board.exportRec();
        if (replay >= 0 && latest >= 0) {
            int k = Math.min(latest, (int)Math.round(replay));
            gun.command(bearing[k],elevation[k],giant?12:24,true);
        } else if (rec <= 1160) {
            traverse(world, rec);
        }
        if (giant) GiantTurret.follow(yard, id, mount);
        if (rec >= 0 && rec <= 1160 && rec % 75 == 0)
            Board.note(String.format(Locale.ROOT, "%s #%d r=%d pos=%.2f,%.2f,%.2f advance=%.2f yaw=%.2f pitch=%.2f parked=%s bore=%d fired=%d hits=%d",
                    model,id,rec,pos.x,pos.y,pos.z,run,gun.gunYawLocal(),gun.gunPitchLocal(),parked,gun.bore(),runs,hits));
    }

    private int targetX() { return Stage.X + impactX; }
    private int targetZ() { return Stage.Z + sign * 34; }

    // Back the two separate earthworks with a core of blast-resistant blocks.
    // This preserves the firing lane after repeated impact-fuzed HE hits.
    private void breastwork(ServerLevel world) {
        // Stay outside the N1000's 21-block-wide hull and the S50 foot corridor.
        int halfWidth=giant ? 5 : 4;
        for (int x=-halfWidth;x<=halfWidth;x++) for (int z=-4;z<=4;z++) {
            int h=9 - Math.max(0,Math.abs(x)-3) - Math.max(0,Math.abs(z)-1)*2;
            for (int y=0;y<h;y++) {
                var p=new BlockPos(targetX()+x,Stage.Y+y,targetZ()+z);
                if (!world.hasChunkAt(p)) throw new IllegalStateException("Earthwork not loaded "+p);
                var layer=(Math.abs(z)<=1 && Math.abs(x)<=4 && y<h-1) ? Blocks.OBSIDIAN
                        : y==h-1 ? Blocks.GRASS_BLOCK
                        : Math.floorMod(x*11+y*17+z,7)==0 ? Blocks.TUFF
                        : ((x+z)&1)==0 ? Blocks.COARSE_DIRT : Blocks.PACKED_MUD;
                world.setBlock(p,layer.defaultBlockState(),2);
            }
        }
    }

    private void traverse(ServerLevel world,int rec) {
        if (giant) gun.checkBarrel();
        // Traverse to contact during the approach, then use the ordinary
        // ground fire-control solver to track the opposing flank position.
        if (rec < 245) {
            control.hold();
        } else {
            double x=targetX()+.5+(next%3-1)*1.4;
            control.aimAt(new double[]{x,Stage.Y+4.2,targetZ()+.5},null,3.0);
        }
        control.tick();
        if (rec < 0) return;
        if (rec < bearing.length) {
            latest=rec;
            bearing[rec]=gun.gunYawLocal();
            elevation[rec]=gun.gunPitchLocal();
        }
        if (next>=cues.length || rec<cues[next]) return;
        if (rec>cues[next]+42) {
            Board.note("CBC missed cue "+model+" r="+rec+" reason="+control.blockReason());
            next++;
            return;
        }
        if (round!=null || !control.ready() || rec-fired<110) {
            if ((rec-cues[next])%8==0)
                Board.note("CBC pending "+model+" r="+rec+" reason="+control.blockReason()
                        +" bore="+gun.bore()+" error="+control.aimError());
            return;
        }
        added=null;
        FIRING.set(this);
        boolean accepted;
        try {
            accepted=control.fire();
        } finally {
            FIRING.remove();
        }
        if (!accepted || added==null || world.getEntity(added.getUUID())!=added) {
            Board.note("CBC launch rejected "+model+" r="+rec+" bore="+gun.bore());
            return;
        }
        round=GunRound.begin(world,added,model,id,rec);
        Board.note("CBC shot "+model+" #"+id+" r="+rec+" proj_"+added.getUUID()
                +" type="+added.getType()+" pos="+added.position()+" vel="+added.getDeltaMovement()
                +" yaw="+gun.gunYawLocal()+" pitch="+gun.gunPitchLocal());
        added=null;
        fired=rec;
        runs++;
        next++;
    }
}

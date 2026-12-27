package field92probe;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.bread.entity.HighresistancebombtansheEntity;
import com.yourname.radaraddon.combat.LaunchIdentity;
import com.yourname.radaraddon.munition.runtime.MunitionRuntime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;

/** Observe stamped rounds on the server, including CBC tracer rounds sent via RoundStream. */
public final class WingAmmo {
    private final ServerLevel level;
    private final long[] ships;
    private final int[] fired = new int[2];
    private final Map<UUID, Entity> pending = new LinkedHashMap<>(), live = new LinkedHashMap<>();
    private boolean overflow;

    WingAmmo(ServerLevel level, long[] ships) {
        this.level = level;
        this.ships = ships;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void joined(EntityJoinLevelEvent event) {
        if (event.getLevel() != level || event.loadedFromDisk() || !level.getServer().isSameThread()) return;
        Entity e = event.getEntity();
        if (e instanceof HighresistancebombtansheEntity) {
            if (ships[0] <= 0 || BreadMissileVsSafety.launchShipId(e) != ships[0]) return;
        } else if (e instanceof AbstractAutocannonProjectile) {
            if (ships[1] <= 0 || LaunchIdentity.hostShip(e) != ships[1]) return;
        } else return;
        if (pending.size() + live.size() >= 256) overflow = true;
        else if (!live.containsKey(e.getUUID())) pending.putIfAbsent(e.getUUID(), e);
    }

    int fired(int i) { return fired[i]; }

    void sample() {
        if (overflow) throw new IllegalStateException("wing ammo capture overflow");
        fired[0] = fired[1] = 0;
        for (var entry : pending.entrySet()) {
            Entity e = entry.getValue();
            // A join notification alone is not a successful addFreshEntity.
            if (level.getEntity(entry.getKey()) != e && !MunitionRuntime.managed(e)) continue;
            int i = e instanceof HighresistancebombtansheEntity ? 0 : 1;
            String type = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString();
            if (i == 1 && !type.equals("createbigcannons:ap_autocannon")
                    && !type.equals("createbigcannons:flak_autocannon")) continue;
            boolean tracer = e instanceof AbstractAutocannonProjectile round && round.isTracer();
            V3.note("WING_JOIN ship=" + ships[i] + " weapon=" + (i == 0 ? "BOMB" : "GUN")
                    + " uuid=" + entry.getKey() + " type=" + type + " tracer=" + tracer
                    + " stamp=" + (i == 0 ? "launch_ship" : "radaraddon_host_ship")
                    + " pos=" + WingPass.vector(e.position()) + " vel=" + WingPass.vector(e.getDeltaMovement().scale(20)));
            fired[i]++;
            live.put(entry.getKey(), e);
        }
        pending.clear();
        for (var it = live.entrySet().iterator(); it.hasNext();) {
            var entry = it.next();
            Entity e = entry.getValue();
            if (e.isRemoved() || e.level() != level || level.getEntity(entry.getKey()) != e) {
                // A disappearance, even beside the target, is never classified as a hit.
                V3.note("WING_LEAVE uuid=" + entry.getKey() + " reason=" + e.getRemovalReason());
                it.remove();
                continue;
            }
            Vec3 v = e.getDeltaMovement().scale(20);
            double yaw = Math.toDegrees(Math.atan2(-v.x, v.z));
            double pitch = -Math.toDegrees(Math.atan2(v.y, Math.hypot(v.x, v.z)));
            V3.note("WING_AMMO {\"id\":\"proj_" + entry.getKey() + "\",\"kind\":\"projectile\",\"type\":\""
                    + BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()) + "\",\"pos\":" + WingPass.vector(e.position())
                    + ",\"yaw\":" + yaw + ",\"pitch\":" + pitch + ",\"roll\":0,\"vel\":" + WingPass.vector(v) + "}");
        }
    }
}

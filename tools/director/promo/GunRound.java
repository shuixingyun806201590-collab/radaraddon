package field92probe;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;

/**
 * Passive, bounded to one physical round. Some CBC explosions bypass Forge's
 * Detonate event. Cache the solid contact BEFORE the shell changes the block,
 * then require evidence from that entity or the block on the following tick.
 * A missing entity alone does not count. No moving or deleting CBC entities.
 */
final class GunRound {
    private final Level level;
    private final Entity projectile;
    private final String model, identifier;
    private final long ship;
    private final int spawn;
    private final Vec3 start;
    private Vec3 last, velocity;
    private BlockHitResult contact;
    private BlockState before;
    private int updated;
    private boolean hit, finished;

    static GunRound begin(ServerLevel world, Entity entity, String model, long shipId, int rec) {
        if (!Board.enabled || entity.level() != world || world.getEntity(entity.getUUID()) != entity)
            throw new IllegalStateException("Not a live server projectile");
        return new GunRound(world, entity, model, shipId, rec);
    }
    private GunRound(ServerLevel world, Entity e, String source, long id, int rec) {
        level = world;
        projectile = e;
        identifier = "proj_" + e.getUUID();
        model = source;
        ship = id;
        start = e.position();
        spawn = rec;
        event(rec, "PROJECTILE_SPAWN", start, e.getDeltaMovement(), "EntityJoinLevelEvent "+net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getKey(e.getType()));
        remember(rec);
    }
    boolean hit() { return hit; }
    private void event(int rec, String type, Vec3 p, Vec3 v, String proof) {
        Stage.event(rec, type, model, ship, identifier, p, v, proof);
    }
    private void remember(int rec) {
        updated = rec;
        last = projectile.position();
        velocity = projectile.getDeltaMovement();
        event(rec, "SAMPLE", last, velocity, "server");
        contact = null;
        before = null;
        if (velocity.lengthSqr() < 1e-6 || velocity.lengthSqr() > 128*128) return;
        Vec3 end = last.add(velocity).add(0, -.025, 0);
        if (!level.hasChunkAt(net.minecraft.core.BlockPos.containing(end))) return;
        BlockHitResult surface = level.clip(new ClipContext(last, end,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, projectile));
        if (surface.getType() != HitResult.Type.BLOCK || !level.hasChunkAt(surface.getBlockPos())) return;
        contact = surface;
        before = level.getBlockState(surface.getBlockPos());
    }

    boolean tick(int rec) {
        if (finished || rec <= updated) return finished;
        Vec3 p = projectile.position();
        Vec3 v = projectile.getDeltaMovement();
        boolean grounded = projectile instanceof AbstractCannonProjectile c && c.isInGround();
        boolean removed = projectile.isRemoved();
        String proof = null;
        if (contact != null && start.distanceToSqr(contact.getLocation()) > 4) {
            if (level.hasChunkAt(contact.getBlockPos()) && before != level.getBlockState(contact.getBlockPos()))
                proof = "solid_contact_block_changed";
            else if (grounded) proof = "solid_contact_CBC_inGround";
            // CBC can mark detonation now and discard the entity on its NEXT tick.
            // Only read the native terminal flag on a verified solid contact.
            else if (!removed && projectile instanceof AbstractCannonProjectile
                    && projectile.saveWithoutId(new net.minecraft.nbt.CompoundTag()).getBoolean("RemoveNextTick"))
                proof = "solid_contact_CBC_terminal";
            else if (removed && projectile.getRemovalReason() == Entity.RemovalReason.DISCARDED)
                proof = "solid_contact_discarded_same_tick";
            else if (v.lengthSqr() < .36 * velocity.lengthSqr() || v.dot(velocity) < 0)
                proof = "solid_contact_stopped_or_bounced";
        }
        if (proof == null && grounded && start.distanceToSqr(p) > 4) proof = "CBC_inGround";
        if (proof != null) {
            Vec3 point = contact != null ? contact.getLocation() : p;
            event(rec, "SAMPLE", point, Vec3.ZERO, proof);
            event(rec, "PROJECTILE_HIT", point, Vec3.ZERO, proof);
            Board.note("CBC contact " + model + " " + identifier + " r=" + rec + " xyz=" + point + " proof=" + proof);
            hit = finished = true;
        } else if (removed || rec - spawn >= 80) {
            Board.note("CBC unresolved " + model + " " + identifier + " r=" + rec + " at=" + p
                    + " last=" + last + " velocity=" + velocity + " reason=" + projectile.getRemovalReason());
            finished = true;
        } else remember(rec);
        return finished;
    }
}

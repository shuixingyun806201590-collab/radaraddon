package com.yourname.radaraddon.logistics;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;

/** Only admitted Forge detonations can destroy a registered FOB. No terrain or VS leases are acquired. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)
public final class PostBlasts {
    private static final ThreadLocal<Boolean> SECONDARY = new ThreadLocal<>();
    private static final Map<SupplyPost, Long> LAST_HIT = new WeakHashMap<>();
    private static Field radius;
    private static boolean failed;
    private PostBlasts() {}

    private static Field radiusField() {
        try {
            // Direct Mojmap classpath in the offline checks; production uses the Forge SRG mapping.
            Field field = Explosion.class.getDeclaredField("radius");
            field.setAccessible(true);
            return field;
        } catch (NoSuchFieldException mapped) {
            return ObfuscationReflectionHelper.findField(Explosion.class, "f_46017_");
        }
    }

    static float power(Explosion explosion) {
        try {
            if (radius == null) radius = radiusField();
            return radius.getFloat(explosion);
        } catch (ReflectiveOperationException | RuntimeException e) {
            failed = true;
            RadarAddonMod.LOGGER.error("[logistics] Could not read explosion radius for FOB detonation", e);
            return 0;
        }
    }

    /** The activation boundary matches the cylindrical wrench selection volume. An unfinished
     * site can take a direct hit but does not project the 96-block chain reaction. */
    static int hit(SupplyPost p, Vec3 center, float power) {
        if (!p.field || p.core == null || p.hp <= 0 || !(power > 0) || !Float.isFinite(power)) return 0;
        double dx = center.x - p.core.getX() - .5, dy = center.y - p.core.getY() - .5, dz = center.z - p.core.getZ() - .5;
        double horizontal = dx * dx + dz * dz, distance = horizontal + dy * dy;
        if (!Double.isFinite(distance) || Math.abs(dy) > SupplyRules.RADIUS
                || horizontal > SupplyRules.RADIUS * SupplyRules.RADIUS) return 0;
        if (SupplyRules.fuse(power)) return p.online() || distance <= 4d * power * power ? p.hp : 0;
        double reach = 4 + 2 * power;
        return distance >= reach * reach ? 0 : (int) Math.ceil(3 * power * (1 - Math.sqrt(distance) / reach));
    }

    static boolean coreCell(BlockPos root, BlockPos pos) {
        return pos != null && pos.getX() >= root.getX() && pos.getX() <= root.getX() + 1
                && pos.getY() >= root.getY() && pos.getY() <= root.getY() + 1
                && pos.getZ() >= root.getZ() && pos.getZ() <= root.getZ() + 1;
    }

    /** An unloaded core remains authoritative in the ledger. A loaded replacement belongs to its own owner. */
    private static boolean registered(ServerLevel level, SupplyPost p) {
        var chunk = level.getChunkSource().getChunkNow(p.core.getX() >> 4, p.core.getZ() >> 4);
        if (chunk == null) return true;
        return chunk.getBlockState(p.core).is(LogisticsRegistry.FOB.get())
                && chunk.getBlockEntity(p.core, LevelChunk.EntityCreationType.CHECK) instanceof SupplyAnchor anchor
                && !anchor.isRemoved() && p.id.equals(anchor.base) && p.owner.equals(anchor.owner);
    }

    private static boolean protect(ServerLevel level, BlockPos root, BlockPos pos) {
        if (!coreCell(root, pos)) return false;
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return false;
        var state = chunk.getBlockState(pos);
        return root.equals(pos) ? state.is(LogisticsRegistry.FOB.get())
                : state.is(LogisticsRegistry.PART.get()) && root.equals(FobPart.root(pos, state));
    }

    static boolean inBounds(SupplyPost p, int area) {
        var zone = p.zone[area];
        return zone != null && zone.fits(area) && zone.inside(p.core, SupplyRules.RADIUS);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void detonate(ExplosionEvent.Detonate event) {
        if (failed || SECONDARY.get() != null || !(event.getLevel() instanceof ServerLevel level)
                || !PostSites.live(level) || !level.getServer().isSameThread()) return;
        var book = SupplyBook.get(level);
        if (book.locked() || book.posts.isEmpty()) return;
        var explosion = event.getExplosion();
        Vec3 center = explosion.getPosition();
        if (center == null || !Double.isFinite(center.lengthSqr())) return;
        BlockPos pos = BlockPos.containing(center);
        if (VsPhysics.isShipyardBlock(level, pos)) {
            Object ship = VsPhysics.shipAt(level, pos);
            if (ship == null) return;
            center = VsPhysics.pointToWorld(ship, center, false);
            if (center == null) return;
        }
        float radius = power(explosion);
        long now = level.getGameTime();
        var destroyed = new ArrayList<SupplyPost>();
        for (var p : book.posts.values()) {
            int damage = hit(p, center, radius);
            if (damage <= 0 || !registered(level, p)) continue;
            // Let HP decide the lifetime of exactly this 2x2x2 core. Keep every other affected block.
            if (!SupplyRules.fuse(radius)) event.getAffectedBlocks().removeIf(cell -> protect(level, p.core, cell));
            // A destruction job may post both entity and terrain descriptors on the same tick.
            if (!SupplyRules.fuse(radius) && LAST_HIT.getOrDefault(p, Long.MIN_VALUE) == now) continue;
            LAST_HIT.put(p, now);
            int before = p.hp;
            p.hp = Math.max(0, before - damage);
            book.setDirty();
            if (p.hp == 0) destroyed.add(p);
            else if (before > 25 && p.hp <= 25) {
                var owner = level.getServer().getPlayerList().getPlayer(p.owner);
                if (owner != null) owner.displayClientMessage(Component.literal("§c" + p.name() + " 核心受损，耐久剩余 " + p.hp + "%"), false);
            }
        }
        if (destroyed.isEmpty()) return;
        SECONDARY.set(true);
        try {
            for (var p : destroyed) destroy(level, book, p, now);
            for (var p : destroyed) {
                if (inBounds(p, 1)) burst(level, p.zone[1].landing(), 8);
                if (inBounds(p, 0)) burst(level, p.zone[0].landing(), 7);
            }
        } finally {
            SECONDARY.remove();
        }
    }

    private static void destroy(ServerLevel level, SupplyBook book, SupplyPost p, long now) {
        book.loss(p.owner, Vec3.atCenterOf(p.core), now, "fob");
        p.stock.clear();
        p.deficits.clear();
        // Only admitted supply stacks still waiting in loaded registered boxes are warehouse cargo.
        if (inBounds(p, 1)) for (long key : p.containers) {
            var pos = BlockPos.of(key);
            if (!p.zone[1].has(pos)) continue;
            var be = Warehouse.existing(level, pos);
            if (!Warehouse.eligible(be)) continue;
            var box = (Container) be;
            for (int i = 0; i < box.getContainerSize(); i++) {
                var stack = box.getItem(i);
                if (stack.isEmpty() || !Warehouse.accepts(stack, Warehouse.key(stack))) continue;
                box.removeItemNoUpdate(i);
                box.setChanged();
            }
        }
        // Deregister before the first block callback. PostSites rehomes only units already in the field.
        if (level.getChunkSource().getChunkNow(p.core.getX() >> 4, p.core.getZ() >> 4) == null) {
            PostSites.deferLoss(level, p.core);
            FobPart.erase(level, p.core);
        } else {
            PostSites.remove(level, p.core, p.id);
            // A successful removal already invokes FobPart.erase via SupplyBlock.onRemove.
            if (!level.getBlockState(p.core).is(LogisticsRegistry.FOB.get())) FobPart.erase(level, p.core);
            else if (!level.removeBlock(p.core, false)) {
                PostSites.deferCell(level, p.core);
                FobPart.erase(level, p.core);
            }
        }
        p.pool.clear();
    }

    private static boolean loaded(ServerLevel level, Vec3 point, int reach) {
        int x = (int) Math.floor(point.x), z = (int) Math.floor(point.z);
        for (int a = (x - reach) >> 4; a <= (x + reach) >> 4; a++)
            for (int b = (z - reach) >> 4; b <= (z + reach) >> 4; b++)
                if (level.getChunkSource().getChunkNow(a,b) == null) return false;
        return true;
    }

    private static void burst(ServerLevel level, Vec3 point, int power) {
        if (!loaded(level, point, 0)) return;
        // Vanilla traces rays even for NONE. Keep its full ray and entity-visibility envelope loaded.
        while (power > 0 && !loaded(level, point, 2 * power + 3)) power--;
        if (power > 0) level.explode(null, point.x, point.y, point.z, power, Level.ExplosionInteraction.NONE);
        else level.playSound(null, point.x, point.y, point.z, SoundEvents.GENERIC_EXPLODE, SoundSource.BLOCKS, 4, .8f);
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, point.x, point.y, point.z, 1, 0, 0, 0, 0);
    }
}

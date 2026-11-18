package com.yourname.radaraddon.grapple;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.munitions.OwnShipCbcBridge;
import com.yourname.radaraddon.munitions.big_cannon.CbcSynchedData;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Method;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.index.CBCMunitionPropertiesHandlers;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.ProjectileContext;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.config.BigCannonProjectilePropertiesComponent;
import rbasamoyai.createbigcannons.munitions.big_cannon.config.InertBigCannonProjectileProperties;
import rbasamoyai.createbigcannons.munitions.config.components.BallisticPropertiesComponent;
import rbasamoyai.createbigcannons.munitions.config.components.EntityDamagePropertiesComponent;

/**
 * GRP-1 the fired grapple hook (card 3.2). In flight it is a CBC inert shell - CBC's own ballistics and clip - at
 * {@link GrappleCannons#MUZZLE_SPEED}, without the big-cannon smoke trail and fly-by whistle (user 11-17: "像捕鲸炮，小动静").
 * Hit, it anchors (server only: the client's clip may run the same callback - review r1 item 12): on the face it hit,
 * in the hit ship's shipyard or in the world; from then on it only base-ticks and sits on its anchor, which the rope
 * manager keeps from the physics report. Entities are passed through (first version hooks ships and terrain only);
 * water without a ship in the same tick is a miss (user 11-17); beyond {@link GrappleCannons#MISS_RANGE} is a miss;
 * a hook nothing bound (a /summon, a fire path not ours) discards itself on its first server tick. Never saved: a rope
 * does not outlive a restart (user decision 4). Top-level class.
 */
public class GrappleHookProjectile extends AbstractBigCannonProjectile {
	private static final MethodHandle CBC_DEFINE_SYNCHED_DATA = CbcSynchedData.hook(MethodHandles.lookup(), GrappleHookProjectile.class, "钩锁钩头");
	/** {@link AbstractCannonProjectile#tick()} past the big-cannon layer (its trail and fly-by sound); null: plain tick. */
	@Nullable
	private static final MethodHandle CANNON_TICK = cannonTick();
	/** Anchor for both sides: {a: anchored, s: ship id (0 = world), x/y/z: the point (shipyard or world)}. */
	private static final EntityDataAccessor<CompoundTag> ANCHOR = SynchedEntityData.defineId(GrappleHookProjectile.class, EntityDataSerializers.COMPOUND_TAG);
	private static boolean tickFallbackLogged;

	private boolean bound;
	private int serverTicks;
	@Nullable
	private Vec3 launch;
	/** Where the hook anchored this tick (server): CBC's clip sets the move to the hit after our callback - put back once. */
	@Nullable
	private Vec3 anchoredAt;

	public GrappleHookProjectile(EntityType<? extends GrappleHookProjectile> type, Level level) {
		super(type, level);
	}

	@Nullable
	private static MethodHandle cannonTick() {
		for (String name : new String[] {"tick", "m_8119_"}) {
			try {
				Method m = AbstractCannonProjectile.class.getDeclaredMethod(name);
				m.setAccessible(true);
				return MethodHandles.lookup().unreflectSpecial(m, GrappleHookProjectile.class);
			} catch (ReflectiveOperationException | RuntimeException ignored) {
				// try the other name
			}
		}
		System.err.println("[RadarGrapple] AbstractCannonProjectile.tick not reachable: the hook flies with the big-cannon trail");
		return null;
	}

	@Override
	protected void defineSynchedData() {
		CbcSynchedData.define(CBC_DEFINE_SYNCHED_DATA, this, this.entityData);
		this.entityData.define(ANCHOR, new CompoundTag());
	}

	/** Called by {@link GrappleCannons#bind} before the hook enters the world. */
	void markBound(Vec3 launchPoint) {
		this.bound = true;
		this.launch = launchPoint;
	}

	public boolean anchored() {
		return this.entityData.get(ANCHOR).getBoolean("a");
	}

	public long anchorShip() {
		return this.entityData.get(ANCHOR).getLong("s");
	}

	public Vec3 anchorPoint() {
		CompoundTag t = this.entityData.get(ANCHOR);
		return new Vec3(t.getDouble("x"), t.getDouble("y"), t.getDouble("z"));
	}

	void setAnchor(long ship, Vec3 point, Vec3 world) {
		CompoundTag t = new CompoundTag();
		t.putBoolean("a", true);
		t.putLong("s", Math.max(0L, ship));
		t.putDouble("x", point.x);
		t.putDouble("y", point.y);
		t.putDouble("z", point.z);
		this.entityData.set(ANCHOR, t);
		this.setDeltaMovement(Vec3.ZERO);
		this.setPos(world.x, world.y, world.z);
		this.anchoredAt = world;
	}

	/** After CBC's tick: if the hook anchored in it, undo the move CBC queued to the hit point (B1 run: 17.5 blocks past the hull). */
	private void settleAnchor() {
		Vec3 at = this.anchoredAt;
		if (at == null) return;
		this.anchoredAt = null;
		this.setDeltaMovement(Vec3.ZERO);
		this.setPos(at.x, at.y, at.z);
	}

	@Override
	public void tick() {
		if (this.anchored()) {
			this.baseTick();
			this.setDeltaMovement(Vec3.ZERO);
			return;
		}
		if (!this.level().isClientSide()) {
			if (!this.bound && ++this.serverTicks > 1) {
				GrappleCannons.unbound(this);
				this.discard();
				return;
			}
			if (this.launch != null && this.position().distanceToSqr(this.launch) > GrappleCannons.MISS_RANGE * GrappleCannons.MISS_RANGE) {
				GrappleCannons.miss(this, "beyond " + (int) GrappleCannons.MISS_RANGE + " blocks");
				this.discard();
				return;
			}
		}
		this.setLocalSoundCooldown(20);                                        // no big-cannon fly-by whistle
		MethodHandle h = CANNON_TICK;
		if (h == null) {
			super.tick();
			this.settleAnchor();
			return;
		}
		ChunkPos c = new ChunkPos(this.blockPosition());
		if (!this.level().isClientSide() && !this.level().hasChunk(c.x, c.z)) return;   // as CBC's big-cannon tick
		try {
			h.invoke(this);
		} catch (Throwable t) {
			if (!tickFallbackLogged) {
				tickFallbackLogged = true;
				System.err.println("[RadarGrapple] hook tick fell back to CBC's: " + t);
				t.printStackTrace();
			}
			super.tick();
		}
		this.settleAnchor();
	}

	@Override
	public void shoot(double x, double y, double z, float velocity, float inaccuracy) {
		super.shoot(x, y, z, GrappleCannons.MUZZLE_SPEED, inaccuracy);       // range from the hook, not from powder
	}

	@Override
	protected AbstractCannonProjectile.ImpactResult calculateBlockPenetration(ProjectileContext ctx, BlockState state, BlockHitResult hit) {
		AbstractCannonProjectile.ImpactResult stop = new AbstractCannonProjectile.ImpactResult(AbstractCannonProjectile.ImpactResult.KinematicOutcome.STOP, false);
		AbstractCannonProjectile.ImpactResult through = new AbstractCannonProjectile.ImpactResult(AbstractCannonProjectile.ImpactResult.KinematicOutcome.PENETRATE, false);
		if (this.level().isClientSide() || this.anchored()) return stop;
		BlockPos cell = hit.getBlockPos();
		if (OwnShipCbcBridge.transparent(this, cell)) return through;            // own ship (TC-2)
		if (state == null || state.getCollisionShape(this.level(), cell).isEmpty()) return through;
		if (!(this.level() instanceof ServerLevel sl) || !GrappleCannons.anchor(this, sl, cell, hit.getDirection())) {
			this.discard();
		}
		return stop;
	}

	@Override
	protected boolean onImpactFluid(ProjectileContext ctx, BlockState blockState, FluidState fluidState, Vec3 impactPos, BlockHitResult fluidHit) {
		if (this.level().isClientSide() || this.anchored()) return false;
		GrappleCannons.miss(this, "into water");                              // user 11-17: water without a ship = a miss
		this.discard();
		return true;
	}

	@Override
	public boolean canHitEntity(Entity entity) {
		return false;                                                         // first version: ships and terrain only
	}

	@Override
	protected boolean onHitEntity(Entity entity, ProjectileContext ctx) {
		return false;
	}

	@Override
	public boolean canLingerInGround() {
		return true;
	}

	@Override
	public boolean shouldBeSaved() {
		return false;
	}

	@Override
	public void remove(Entity.RemovalReason reason) {
		super.remove(reason);
		if (!this.level().isClientSide()) GrappleCannons.hookGone(this, reason);
	}

	/**
	 * Every way out of the world, the chunk unloading under a flying hook among them: that is setRemoved(UNLOADED_TO_CHUNK),
	 * which never calls remove(), but Forge calls this when the level stops tracking the entity. Without it the hook's shot
	 * stayed in GrappleCannons' table until a restart and counted against the 64 (B-a review r1, medium 1).
	 */
	@Override
	public void onRemovedFromWorld() {
		super.onRemovedFromWorld();
		if (!this.level().isClientSide()) {
			Entity.RemovalReason why = this.getRemovalReason();
			GrappleCannons.hookGone(this, why == null ? Entity.RemovalReason.UNLOADED_TO_CHUNK : why);
		}
	}

	@Override
	public BlockState getRenderedBlockState() {
		BlockState s = RadarAddonMod.GRAPPLE_HOOK_BLOCK.get().defaultBlockState();
		return s.hasProperty(BlockStateProperties.FACING) ? s.setValue(BlockStateProperties.FACING, Direction.NORTH) : s;
	}

	@Nonnull
	@Override
	public EntityDamagePropertiesComponent getDamageProperties() {
		return this.properties().damage();
	}

	@Nonnull
	@Override
	protected BigCannonProjectilePropertiesComponent getBigCannonProjectileProperties() {
		return this.properties().bigCannonProperties();
	}

	@Nonnull
	@Override
	protected BallisticPropertiesComponent getBallisticProperties() {
		return this.properties().ballistics();
	}

	private InertBigCannonProjectileProperties properties() {
		InertBigCannonProjectileProperties p = CBCMunitionPropertiesHandlers.INERT_BIG_CANNON_PROJECTILE.getPropertiesOf(this);
		return p != null ? p : new InertBigCannonProjectileProperties(BallisticPropertiesComponent.DEFAULT,
				EntityDamagePropertiesComponent.DEFAULT, BigCannonProjectilePropertiesComponent.DEFAULT);
	}
}

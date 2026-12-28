package com.yourname.radaraddon.ai.ground.body;

import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.verr1.taov.mixinduck.ICannonAccess;
import com.yourname.radaraddon.ai.ground.GroundRcwsGun;
import com.yourname.radaraddon.ai.ground.GroundTacCrew;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.blueprint.BlueprintBlockNbt;
import com.yourname.radaraddon.ordnance.OrdinanceTelBlockEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * GV-3 L9 → VS: one AI tank being built from a {@link GroundBlueprint}, a few server ticks long (PL-007: our own path, no
 * TAOV pool ship; GV-9 / GV-16: T-72 and the IFVs are TAOV pool ships when TAOV knows their schematic, {@link #taovTick}). Steps, one per tick:
 * <ol>
 * <li>place the blocks (with the CBC cannon BE data) in the world, nose south, onto air / replaceable cells only, then
 * {@code createShipWithBlocks}, then write the BE data again in the shipyard (GV-8: VS moves the blocks one by one and every CBC cannon
 * block taken out of the world clears its neighbours' Connections, {@code BigCannonBaseBlock.onRemove → onRemoveCannon}, before they
 * are copied; without this the gun reaches the shipyard unlinked and CBC cannot assemble it);</li>
 * <li>turn the hull to the requested heading (VS teleport about its own centre; blocks stay unrotated in the shipyard,
 * so no block state or BE direction is rewritten);</li>
 * <li>super glue the turret boxes in the shipyard (VS keeps create:super_glue there);</li>
 * <li>assemble the {@code ordinance_tel}: TK-005 peels the CBC mount and assembles the gun as the nested elevation level. A failed
 * attempt is explained by {@link GroundTurretProbe} (which silent return of {@code assemble()}, Create's exception text, TEL state /
 * facing, telYard against the TEL actually found, anchor, glue, gun links): logged on the first miss and in the final result.</li>
 * </ol>
 * Overworld only (DIM-1 rule for campaign units). Top-level class.
 */
public final class GroundTankBuild {
	private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();
	static final int ASSEMBLE_TRIES = 40;
	/** GV-9 TAOV mode: ticks to wait for TAOV's hull / its mount BE, and the spawn point's lift over the ground (hull centre). */
	static final int TAOV_HULL_WAIT = 200, TAOV_MOUNT_WAIT = 40;
	/** GV-16d: + 0.375 m — the bundled T-72's heavy tracks ship with 6 px of hydropneumatic lift (tools/ai/t72_hydro.py), the hull rides that much higher. */
	static final double TAOV_LIFT = 1.9;
	/**
	 * GV-16: TAOV teleports the ship's centre of mass to the spawn point; a blueprint with {@code gv.comAll} is lifted that high plus this
	 * drop (VS block masses are not the generator's table: a hull spawned a little high falls, one spawned low is stuck in the ground).
	 */
	static final double TAOV_DROP = 0.6;

	final ServerLevel level;
	final GroundBlueprint bp;
	/** Ground point under the turret ring, and the nose heading (MC yaw, deg). */
	final Vec3 ground;
	final double headingDeg;
	private Vec3 taovSpawnCenter;
    private java.util.function.BooleanSupplier street;
    public void streetCheck(java.util.function.BooleanSupplier check){street=check;}
	int step;
	/** GV-12: the reference turret was grafted onto a turret-less blueprint (once). */
	boolean grafted;
	int tries;
	@Nullable
	Object ship;
	long shipId;
	BlockPos center;
	BlockPos telYard;
	final List<BlockPos> placed = new ArrayList<>();
	String result = "";
	boolean done;
	boolean ok;
	/** GV-8: blocks whose BE data was written again in the shipyard; the hull was made but the turret would not assemble (and why). */
	int restamped;
	boolean turretFailed;
	String turretWhy = "";
	/**
	 * GV-9 phase 2: the hull is the player-saved TAOV schematic ({@link GroundTaovSpawn#T72}) spawned by TAOV, the turret its CBC mount
	 * (+ cannon_companion), which GV assembles and lays itself. Steps: spawn → wait for the hull, turn it → find the mount → assemble.
	 */
	boolean taov;
    String alliedTeam, frontSlug;
    private boolean frontStamped;
    private Object s50Identity;
    private java.util.UUID campaignUnit;
    private long farContact;
    public void farContact(long id){farContact=id;}
    private boolean waitOrSuppress(){
        if(farContact<=0)return false;
        int state=com.yourname.radaraddon.campaign.CampaignFarShells.prepare(level,farContact,bp,shipId,telYard);
        if(state<0)return true; // Retry this step, without spawning another hull or lifting the barrel.
        if((state&1)==0)return false;
        finish(true,"Hull restored with disabled turret");
        return true;
    }
    public void campaignUnit(java.util.UUID unit) { this.campaignUnit=unit; }
	/** GV-16: the TAOV schematic ({@link GroundTaovSpawn#keyFor}); null on the old path. */
	@Nullable
	String taovKey;
	int waited;

	GroundTankBuild(ServerLevel level, GroundBlueprint bp, Vec3 ground, double headingDeg) {
		this.level = level;
		this.bp = bp;
		this.ground = ground;
		this.headingDeg = headingDeg;
	}

	/** Blueprint origin so that the turret column stands on {@code ground}, hull one block up (tracks drop 0.5 m). */
	BlockPos origin() {
		return origin(bp, ground);
	}

	static BlockPos origin(GroundBlueprint bp, Vec3 ground) {
		return BlockPos.containing(ground.x - bp.tel.getX(), Math.floor(ground.y) + 1 - bp.tel.getY(), ground.z - bp.tel.getZ());
	}

	void tick() {
		if (done) {
			return;
		}
		try {
			if(step==0 && !bp.stalker() && street!=null && !street.getAsBoolean()){
                finish(false,"街面已被占用，重新选点");
                return;
            }
            if (taov) {
                taovTick();
			} else if (step == 0) {
				place();
			} else if (step == 1) {
				turn();
			} else if (step == 2) {
				if(waitOrSuppress())return;
                else if (bp.unarmed()) {
					finish(true, "ship " + shipId + " unarmed hull; ground driver ready");
				} else if (bp.rcws()) {
					// GV-15: the IFV's heavy RCWS is one block entity — nothing to glue, no turret to assemble
					finish(true, "ship " + shipId + " IFV hull, heavy RCWS at " + (telYard == null ? "?" : telYard.toShortString()));
				} else {
					glue();
				}
			} else {
				assemble();
			}
		} catch (RuntimeException e) {
			finish(false, "exception " + e);
			LOG.warn("[GV-3] tank build failed at step {}", step, e);
		}
	}

	private void place() {
		if (level.dimension() != Level.OVERWORLD) {
			finish(false, "not the overworld");
			return;
		}
		BlockPos o = origin();
		for (BlockPos rel : bp.positions) {
			BlockPos p = o.offset(rel);
			if (!level.isLoaded(p)) {
				finish(false, "area not loaded at " + p.toShortString());
				return;
			}
			BlockState there = level.getBlockState(p);
			if (!there.isAir() && !there.canBeReplaced()) {
				finish(false, "blocked by " + there.getBlock() + " at " + p.toShortString());
				return;
			}
		}
		for (int i = 0; i < bp.positions.size(); i++) {
			BlockPos p = o.offset(bp.positions.get(i));
			level.setBlock(p, bp.states.get(i), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			placed.add(p);
		}
		for (int i = 0; i < bp.positions.size(); i++) {
			CompoundTag data = bp.data.get(i);
			if (data == null) {
				continue;
			}
			BlockPos p = placed.get(i);
			BlockEntity be = level.getBlockEntity(p);
			if (be != null) {
				CompoundTag tag = be.saveWithFullMetadata();
				tag.merge(data);
				tag.putInt("x", p.getX());
				tag.putInt("y", p.getY());
				tag.putInt("z", p.getZ());
				be.load(tag);
				be.setChanged();
			}
		}
		center = o.offset(bp.tel);
		ship = VS2ShipOps.createShipWithBlocks(level, center, placed);
		if (ship == null) {
			for (BlockPos p : placed) {
				level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			}
			finish(false, "createShipWithBlocks failed");
			return;
		}
		shipId = VsPhysics.shipId(ship);
		telYard = BlueprintBlockNbt.toShipyardPos(ship, center, center);
		if (bp.rcws()) telYard = BlueprintBlockNbt.toShipyardPos(ship, center, o.offset(bp.mount));   // GV-15: the heavy RCWS, not the hull cell under it
		VS2ShipOps.renameShip(ship, "ai_ground_" + bp.name + "_" + shipId);
		restampData();
		step = 1;
	}

	private ServerLevel yard() {
		ServerLevel yard = VS2ReflectionHelper.resolveShipyardLevel(ship, level);
		return yard == null ? level : yard;
	}

	private BlockPos yardPos(int i) {
		return BlueprintBlockNbt.toShipyardPos(ship, center, placed.get(i));
	}

	/**
	 * GV-8: VS {@code relocateBlock} saves a block's BE, then sets its world cell to air: CBC {@code onRemoveCannon} clears the
	 * Connections face of each cannon neighbour still in the world, and those neighbours are copied that way. All blocks are in the
	 * shipyard now (nothing more is removed), so the blueprint data written here stays.
	 */
	private void restampData() {
		ServerLevel yard = yard();
		for (int i = 0; i < bp.positions.size(); i++) {
			CompoundTag data = bp.data.get(i);
			if (data == null) {
				continue;
			}
			BlockPos p = yardPos(i);
			BlockEntity be = ExistingBlockEntities.get(yard, p);
			if (be == null) {
				continue;
			}
			CompoundTag tag = be.saveWithFullMetadata();
			tag.merge(data);
			tag.putInt("x", p.getX());
			tag.putInt("y", p.getY());
			tag.putInt("z", p.getZ());
			be.load(tag);
			be.setChanged();
			BlockState st = yard.getBlockState(p);
			yard.sendBlockUpdated(p, st, st, Block.UPDATE_CLIENTS);
			restamped++;
		}
		int broken = cannonLinksBroken(yard);
		if (broken > 0) {
			LOG.warn("[GV-8] tank {} ship {}: {} gun blocks still differ from the blueprint Connections after the restamp", bp.name, shipId, broken);
		}
	}

	/** Gun blocks whose BE Connections in the shipyard differ from the blueprint's (0 = the gun is linked as built). */
	int cannonLinksBroken(ServerLevel yard) {
		int broken = 0;
		for (int i = 0; i < bp.positions.size() && i < placed.size(); i++) {
			CompoundTag data = bp.data.get(i);
			if (data == null || !data.contains("Connections", Tag.TAG_LIST)) {
				continue;
			}
			BlockEntity be = ExistingBlockEntities.get(yard, yardPos(i));
			if (be == null || !names(be.saveWithoutMetadata().getList("Connections", Tag.TAG_STRING)).equals(names(data.getList("Connections", Tag.TAG_STRING)))) {
				broken++;
			}
		}
		return broken;
	}

	private static Set<String> names(ListTag l) {
		Set<String> out = new HashSet<>();
		for (int i = 0; i < l.size(); i++) {
			out.add(l.getString(i));
		}
		return out;
	}

	private void turn() {
		double yaw = Math.toRadians(headingDeg - bp.localHeading());
		if (drop>0 || Math.abs(Math.sin(yaw)) > 1.0e-6 || Math.cos(yaw) < 0) {
			// A newly repaired TAOV pool ship can still expose the empty hull's
			// pivot for one tick. Feeding that transient position back to VS for
			// yaw drove an N-54 31.5 blocks into the ground. Use the actual spawn
			// request, not a fixed correction. The direct block build turns in place.
			Vec3 at = taovSpawnCenter != null ? taovSpawnCenter : VsPhysics.worldPos(ship);
			// local +z (nose) -> world (-sin ψ, 0, cos ψ): a rotation of -ψ about +y
			Quaterniond q = new Quaterniond().rotateY(-yaw);
			if (at != null) {
				VsPhysics.teleportPose(level, ship, at, q);
			}
		}
		step = 2;
	}

	private void glue() {
		ServerLevel yard = yard();
		BlockPos o = origin();
		for (int[] b : bp.glue) {
			BlockPos lo = BlueprintBlockNbt.toShipyardPos(ship, center, o.offset(b[0], b[1], b[2]));
			BlockPos hi = BlueprintBlockNbt.toShipyardPos(ship, center, o.offset(b[3], b[4], b[5]));
			AABB box = new AABB(Math.min(lo.getX(), hi.getX()), Math.min(lo.getY(), hi.getY()), Math.min(lo.getZ(), hi.getZ()),
					Math.max(lo.getX(), hi.getX()) + 1, Math.max(lo.getY(), hi.getY()) + 1, Math.max(lo.getZ(), hi.getZ()) + 1);
			yard.addFreshEntity(new SuperGlueEntity(yard, box));
		}
		step = 3;
	}

	private void assemble() {
		ServerLevel yard = yard();
		BlockEntity be = ExistingBlockEntities.get(yard, telYard);
		if (be instanceof OrdinanceTelBlockEntity tel) {
			if (!tel.taov$isAssembled()) {
				tel.assemble();
			}
			if (tel.taov$isAssembled()) {
				if (!GroundTurretProbe.gunMounted(tel)) {
					// TK-005 assembles the gun in the same call; none riding = CBC refused it (e.g. unlinked Connections): no gun to fire
					turretFailed = true;
					turretWhy = GroundTurretWhy.GUN_MISSING;
					finish(false, "turret did not assemble: " + turretWhy + " (" + GroundTurretWhy.text(turretWhy) + ") | telYard " + telYard.toShortString()
							+ " | cannon links broken " + cannonLinksBroken(yard) + " (restamped " + restamped + ")");
					return;
				}
				finish(true, "ship " + shipId + " turret assembled" + (tries > 0 ? " on attempt " + (tries + 1) : ""));
				return;
			}
		}
		++tries;
		if (tries != 1 && tries < ASSEMBLE_TRIES) {
			return;
		}
		String[] why = GroundTurretProbe.explain(this, yard);
		if (tries == 1) {
			LOG.warn("[GV-8] tank {} ship {}: turret assembly attempt 1 failed: {} ({}) | {}", bp.name, shipId, why[0], GroundTurretWhy.text(why[0]), why[1]);
			return;
		}
		turretFailed = true;
		turretWhy = why[0];
		finish(false, "turret did not assemble after " + tries + " attempts: " + why[0] + " (" + GroundTurretWhy.text(why[0]) + ") | " + why[1]);
	}

    private int blankWait, drop;
    public void dropHeight(int height){if(bp.stalker())drop=Math.max(0,Math.min(48,height));}

	private void taovTick() {
		if (step == 0) {
			if (level.dimension() != Level.OVERWORLD) {
				finish(false, "not the overworld");
				return;
			}
            // Tanks share TAOV's pool. A build may also be running outside a
            // campaign; keep its original fallback when that clock is disabled.
            if (blankWait < 120 && com.yourname.radaraddon.campaign.CampaignSavedData.get(level)
                    .waitForGroundBlank(level)) {
                blankWait++;
                return;
            }
            // A large clearance check is needed only once the pool slot is available.
            if ((bp.stalker() || "n1000".equals(bp.name)) && street!=null && !street.getAsBoolean()) {
                finish(false,bp.name+" 展开空间已被占用，请重选落点");
                return;
            }
			long[] id = new long[1];
			taovSpawnCenter = ground.add(0.0, street == null ? taovLift(bp) : streetLift(), 0.0);
			String why = GroundTaovSpawn.spawn(level, taovKey == null ? GroundTaovSpawn.T72 : taovKey, taovSpawnCenter, id, alliedTeam);
			if (why != null) {
				finish(false, why);
				return;
			}
			shipId = id[0];
            if (bp.stalker()) s50Identity=GroundTaovSpawn.stalkerIdentity(level,shipId);
            // Persist this spawn's identity before assembly. TAOV may later reuse the same ship number.
            if(frontSlug!=null && VsPhysics.shipById(level,shipId) instanceof org.valkyrienskies.core.api.ships.ServerShip hull){
                hull.setSlug(frontSlug);
                frontStamped=true;
            }
			step = 1;
			return;
		}
        if (bp.stalker() && (s50Identity==null || s50Identity!=GroundTaovSpawn.stalkerIdentity(level,shipId))) {
            finish(false,"S50 已回池或所属实例已更换");
            return;
        }
		if (step == 1) {
			ship = VsPhysics.shipById(level, shipId);
			if (ship == null) {
				if (++waited >= TAOV_HULL_WAIT) {
					finish(false, "TAOV hull " + shipId + " never appeared");
				}
				return;
			}
			waited = 0;
			if(frontSlug!=null){
                if(!(ship instanceof org.valkyrienskies.core.api.ships.ServerShip hull)
                        || com.yourname.radaraddon.arena.TaovAiBridge.availableNow().contains(shipId)
                        || frontStamped && !frontSlug.equals(hull.getSlug())){
                    shipId=0;
                    finish(false,"front hull changed before assembly");
                    return;
                }
                if(!frontStamped)hull.setSlug(frontSlug);
            }
            turn();   // same pose rule as the old path: nose south in the blueprint, turned about the hull centre
			step = 2;
			return;
		}
        if (step==2 && bp.stalker()) {
            // The matching S50 ground core owns assembly. TAOV also uses it on direct /cai spawn.
            var core=com.yourname.radaraddon.limb.StalkerCore.bound(shipId);
            if (VsPhysics.shipId(VsPhysics.shipById(level,shipId))!=shipId) {
                finish(false,"S50 船体已回池或更换");
                return;
            }
            if (core!=null && campaignUnit!=null) {
                core.assign(campaignUnit);
                if(drop>0 && core.matches(campaignUnit))core.dropAt(ground.add(0,1,0));
                if (!core.matches(campaignUnit)) { finish(false,"S50 已归属其他战役单位"); return; }
            }
            if (core!=null && core.ready()) {
                telYard=core.position();
                finish(true,core.status());
            } else if ((core!=null && core.failed()) || ++waited>=TAOV_MOUNT_WAIT) {
                finish(false,core==null ? "未找到匹配的 S50 地面核心" : core.status());
                if (core!=null) core.abortBuild(level,ship);
                else if (s50Identity!=null && GroundTaovSpawn.stalkerIdentity(level,shipId)==s50Identity)
                    com.verr1.taov.unstable.AIServer.MANAGER.discard(shipId);
            }
            return;
        }
        if (step == 2 && bp.unarmed()) {
            if (com.yourname.radaraddon.arena.TaovAiBridge.pooled(shipId)) {
                finish(false, "TAOV " + bp.name + " returned to pool during initialization");
                return;
            }
            AABB bounds = VsPhysics.localBounds(ship);
            boolean core = false;
            if (bounds != null) for (BlockPos p : BlockPos.betweenClosed(
                    BlockPos.containing(bounds.minX, bounds.minY, bounds.minZ),
                    BlockPos.containing(bounds.maxX, bounds.maxY, bounds.maxZ))) {
                BlockEntity be = ExistingBlockEntities.get(yard(), p);
                if (be instanceof com.yourname.radaraddon.ai.ground.core.GroundCoreBlockEntity) {
                    telYard = p.immutable(); core = true; break;
                }
            }
            if (++waited < 10) return; // allow wheel attachments and physics mass to settle
            double mass = GroundTaovTurret.inertiaMass(ship);
            String hp = core ? GroundTaovTurret.rebaseline(yard(), ship, mass) : "not reset (no ground core)";
            if (!hp.startsWith("not ")) {
                finish(true, "ship " + shipId + " TAOV " + bp.name + ", full-health mass " + hp);
            } else if (waited >= TAOV_MOUNT_WAIT) finish(false, "TAOV " + bp.name + " initialization: " + hp);
            return;
        }
		if (step == 2 && bp.rcws()) {
			// GV-16: the IFV's heavy RCWS is one block entity (TAOV loads its ammo tag a few ticks after the blocks): nothing to assemble
			telYard = GroundRcwsGun.find(level, shipId);
			if (telYard == null) {
				if (++waited >= TAOV_MOUNT_WAIT) {
					turretFailed = true;
					turretWhy = "station-missing";
					finish(false, "IFV hull " + shipId + ": no heavy RCWS found on the TAOV ship");
				}
				return;
			}
			double mass = GroundTaovTurret.inertiaMass(ship);
			finish(true, "ship " + shipId + " TAOV hull (" + taovKey + "), heavy RCWS at " + telYard.toShortString() + ", mass " + Math.round(mass)
					+ " kg, TAOV full-health mass " + GroundTaovTurret.rebaseline(yard(), ship, mass));
			return;
		}
		if (step == 2) {
			telYard = "n1000".equals(bp.name) ? GiantTurret.primary(yard(), ship) : findMount(yard(), ship);
			if (telYard == null) {
				if (++waited >= TAOV_MOUNT_WAIT) {
					turretFailed = true;
					turretWhy = "mount-missing";
					finish(false, "turret did not assemble: mount-missing (TAOV 船里找不到 CBC 炮座)");
				}
				return;
			}
            if(waitOrSuppress())return;
			step = 3;
			return;
		}
		ServerLevel yard = yard();
		// GV-12: a blueprint saved by TAOV's ai_schematic with the turret assembled has no gun / turret shell on the hull: put the
		// reference turret back before assembling (only into empty cells; GroundTurretGraft)
		if ("t72".equals(bp.name) && !grafted && !GroundTurretGraft.gunPresent(yard, telYard)
				&& !GroundTaovTurret.isAssembled(yard, telYard)) {
			grafted = true;
			String g = GroundTurretGraft.graft(yard, telYard);
			if (g.startsWith("!")) LOG.warn("[GV-12] tank ship {}: blueprint has no turret and the reference could not be grafted: {}", shipId, g.substring(1));
			else LOG.info("[GV-12] tank ship {}: blueprint had no turret (saved with it assembled?); grafted the reference turret: {}", shipId, g);
			return;   // assemble next tick (block entities settle)
		}
		// mount, then its cannon_companion, then TAOV's full-health mass, in one call (GroundTaovTurret)
		String why = "n1000".equals(bp.name) ? GiantTurret.assemble(yard, ship, telYard, shipId)
                : GroundTaovTurret.bringUp(yard, ship, telYard, shipId);
		if (why == null) {
			finish(true, "ship " + shipId + " TAOV hull, turret assembled" + (tries > 0 ? " on attempt " + (tries + 1) : ""));
			return;
		}
		if (++tries < ASSEMBLE_TRIES) {
			if (tries == 1) LOG.warn("[GV-9] tank ship {}: mount assembly attempt 1 failed: {}", shipId, why);
			return;
		}
		turretFailed = true;
		turretWhy = "mount-assembly";
		finish(false, "turret did not assemble after " + tries + " attempts: mount-assembly | " + why);
	}

	/** Spawn point height over the ground: the blueprint's centre of mass + {@link #TAOV_DROP}, else the T-72's {@link #TAOV_LIFT}. */
	static double taovLift(GroundBlueprint bp) {
        // Assembled S50 feet stand ~9.14 blocks below the hip. Allow for four ticks of settling.
        if (bp.stalker()) return 11.5;
		return bp.comHeight > 0.5 && !"t72".equals(bp.name) ? bp.comHeight + TAOV_DROP : TAOV_LIFT;
	}

    /** Revalidate before committing both infantry squads. Never discard a reused pool slot. */
    public boolean sameStalker() {
        var bound=com.yourname.radaraddon.limb.StalkerCore.bound(shipId);
        return bp.stalker() && s50Identity!=null && s50Identity==GroundTaovSpawn.stalkerIdentity(level,shipId)
                && (campaignUnit==null || bound==null || bound.matches(campaignUnit));
    }
    public boolean ownsStalker() {
        var core=com.yourname.radaraddon.limb.StalkerCore.bound(shipId);
        return done && ok && sameStalker() && core!=null && core.ready();
    }
    public void cancelStalker() {
        if (ownsStalker()) com.verr1.taov.unstable.AIServer.MANAGER.discard(shipId);
    }

    private double streetLift(){
        if (bp.stalker()) return 1.0+taovLift(bp)+drop;
        // ground.y is the street block, so start above its top face. IFV8 inherited the taller truck's 4.5 m offset.
        double center=bp.comHeight;
        if(center<=0.5 || center>=bp.size.getY())center=bp.size.getY()*.5;
        return 1.0+center+TAOV_DROP;
    }

    public static BlockPos findMountPublic(ServerLevel yard, Object ship) {
		return findMount(yard, ship);
	}

	/** The hull's CBC cannon mount (TAOV duck {@link ICannonAccess}; not our ordinance_tel), scanning its shipyard box; null = none yet. */
	@Nullable
	static BlockPos findMount(ServerLevel yard, Object ship) {
		AABB box = VsPhysics.localBounds(ship);
		if (box == null) return null;
		for (BlockPos p : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
			BlockEntity be = ExistingBlockEntities.get(yard, p);
			if (be instanceof ICannonAccess && !(be instanceof OrdinanceTelBlockEntity)) return p.immutable();
		}
		return null;
	}

	private void finish(boolean success, String why) {
		if (success && taov && shipId > 0 && !bp.stalker()) {
			// GV-16: TAOV hands out pooled ship ids again: the debit / bar of the last hull on this id is not this one's. The bar is set now,
			// from the full-health mass, not left to the 100 t default (11-03 log: one AP hit debited 30 t from a 14 t T-72)
			AiCombatMass.clear(shipId);
			double m = GroundTaovTurret.inertiaMass(ship);
			if (m > 1.0 && Double.isFinite(m)) AiCombatMass.noteHpSpan(shipId, m * (1.0 - GroundTacCrew.MASS_DEADLINE));
		}
		done = true;
		ok = success;
		result = why;
		LOG.info("[GV-3] tank {} build {}: {}", bp.name, success ? "done" : "failed", why);
	}
}

package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.valkyrienskies.core.api.ships.LoadedShip;
import org.valkyrienskies.mod.common.VSGameUtilsKt;
import org.valkyrienskies.mod.common.util.EntityDraggingInformation;
import org.valkyrienskies.mod.common.util.IEntityDraggingInformationProvider;

/**
 * VSPEED-2b: the ship that carries an entity right now, as VS itself has it, and how fast that ship goes. What stands on
 * a ship is dragged along by VS (its record of the ship last stood on); what sits in a seat rides an entity that lives
 * in the ship's own chunks. Read at the moment it is asked, not worked out from where the entity has been: so it is
 * right in the first tick of a take-off and after a tick that took seconds, when a speed measured over the last half
 * second is not (11-18, container: six ships taking off a second after they had stopped over land never seen; one
 * player dragged over a chunk border at 20 m/s had the server wait ten seconds for that chunk, and nothing after that
 * counted as fast any more).
 */
public final class VsCarried {
	private static boolean said;

	private VsCarried() {
	}

	/** The loaded ship carrying this entity: its seat's ship, else the ship it last stood on (VS dragging info); null if none. Server thread. */
	@javax.annotation.Nullable
	public static LoadedShip ship(Entity e) {
		try {
			Entity root = e.getRootVehicle();
			LoadedShip ship = VSGameUtilsKt.getShipObjectManagingPos(e.level(), root.blockPosition());
			if (ship == null && root != e) ship = VSGameUtilsKt.getShipObjectManagingPos(e.level(), e.blockPosition());
			if (ship == null && e instanceof IEntityDraggingInformationProvider p) {
				EntityDraggingInformation d = p.getDraggingInformation();
				Long id = d == null || !d.isEntityBeingDraggedByAShip() ? null : d.getLastShipStoodOn();
				if (id != null) ship = VSGameUtilsKt.getShipObjectWorld(e.level()).getLoadedShips().getById(id);
			}
			return ship;
		} catch (Throwable t) {
			return null;
		}
	}

	/** The square of the speed over the ground (m/s) of the ship that carries this entity; -1: none does, or it is not loaded. Server thread. */
	public static double speed2(Entity e) {
		try {
			LoadedShip ship = null;
			Entity root = e.getRootVehicle();
			if (root != e) ship = VSGameUtilsKt.getShipObjectManagingPos(e.level(), root.blockPosition());
			if (ship == null && e instanceof IEntityDraggingInformationProvider p) {
				EntityDraggingInformation d = p.getDraggingInformation();
				Long id = d == null || !d.isEntityBeingDraggedByAShip() ? null : d.getLastShipStoodOn();
				if (id != null) ship = VSGameUtilsKt.getShipObjectWorld(e.level()).getLoadedShips().getById(id);
			}
			if (ship == null) return -1;
			Vec3 v = VS2ReflectionHelper.getShipVelocity(ship);
			if (v == null) return -1;
			return v.x() * v.x() + v.z() * v.z();
		} catch (Throwable t) {
			if (!said) {
				said = true;
				RadarAddonMod.LOGGER.warn("[VsCarried] could not read which ship carries an entity; players on ships count as fast by their own speed only", t);
			}
			return -1;
		}
	}
}

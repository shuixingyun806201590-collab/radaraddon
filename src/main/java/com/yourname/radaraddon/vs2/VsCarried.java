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

	/** The drag pass can already have aged this tick's support contact from zero to one.
	 * Ignore the longer carry-over window after stepping off. No ship lookup in the camera pass. */
	public static long deckId(Entity entity) {
		if (!entity.onGround() || entity.isPassenger() || !(entity instanceof IEntityDraggingInformationProvider provider)) return 0;
		EntityDraggingInformation drag = provider.getDraggingInformation();
		if (drag == null || drag.getTicksSinceStoodOnShip() > 1) return 0;
		Long id = drag.getLastShipStoodOn();
		return id != null && id > 0 ? id : 0;
	}

	public static double speed2(Entity e) {
		Vec3 v = velocity(e);
		return v == null ? -1 : v.x * v.x + v.z * v.z;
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

	/** Current world velocity in m/s, using the same seat/dragging witness as the fast-player gate. */
	@javax.annotation.Nullable
	static Vec3 velocity(Entity e) {
		try {
			LoadedShip ship = null;
			Entity root = e.getRootVehicle();
			if (root != e) ship = VSGameUtilsKt.getShipObjectManagingPos(e.level(), root.blockPosition());
			if (ship == null && e instanceof IEntityDraggingInformationProvider p) {
				EntityDraggingInformation d = p.getDraggingInformation();
				Long id = d == null || !d.isEntityBeingDraggedByAShip() ? null : d.getLastShipStoodOn();
				if (id != null) ship = VSGameUtilsKt.getShipObjectWorld(e.level()).getLoadedShips().getById(id);
			}
			return ship == null ? null : VS2ReflectionHelper.getShipVelocity(ship);
		} catch (Throwable t) {
			if (!said) {
				said = true;
				RadarAddonMod.LOGGER.warn("[VsCarried] could not read which ship carries an entity; players on ships count as fast by their own speed only", t);
			}
			return null;
		}
	}
}

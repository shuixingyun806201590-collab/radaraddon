package com.yourname.radaraddon.ai.ground.gun;

/**
 * GV-3: what {@link GroundGunnery} needs from one real turret. The game implementation is {@link GroundTurretMount}
 * (ordinance_tel azimuth + CBC mount elevation on a VS hull); the offline closed loop implements the same interface with
 * a simulated hull, TEL servo and CBC round. World units are blocks (= m); angles follow {@link GroundGunFrame}.
 * Top-level interface.
 */
public interface GroundTurretPort {
	/** Bore empty or holding the spent cartridge. */
	int BORE_EMPTY = 0;
	/** AP shot seated, cartridge still missing. */
	int BORE_SHOT = 1;
	/** Shot + full cartridge: fireShot will launch. */
	int BORE_READY = 2;
	/** Bore unreadable (gun not assembled, breech open, foreign load). */
	int BORE_UNKNOWN = -1;

	/** Turret and gun assembled, hull present in this level. */
	boolean alive();

	long gameTime();

	/** Ship -> world rotation {x, y, z, w}. */
	double[] shipRotation();

	/** World-frame angular velocity, rad/s. */
	double[] shipOmega();

	/** World position of the ship (VS positionInWorld). */
	double[] shipWorld();

	/** World velocity (m/s) of a world point carried by the hull: VS hands it to every round spawned in the shipyard. */
	double[] pointVelocity(double[] worldPoint);

	/** Gun pitch pivot (trunnion block centre) in the world. */
	double[] trunnionWorld();

	/** Current turret yaw in the ship frame (deg, MC convention). */
	double gunYawLocal();

	/** Current gun pitch in the ship frame (deg, up positive). */
	double gunPitchLocal();

	/**
	 * Commands both axes in the ship frame. The azimuth TEL slews to it at {@code yawSlewDps} from its next tick; the CBC
	 * elevation follows at once (the caller rate-limits it). {@code urgent} = the caller is about to fire, send now.
	 */
	void command(double yawLocal, double pitchLocal, double yawSlewDps, boolean urgent);

	int bore();

	/** Pushes one AP shot ({@code cartridge=false}) or one full big cartridge into the breech; false = not accepted now. */
	boolean insert(boolean cartridge);

	/** GV-21: the same with the shot's kind - HE (fuzed, impact) when {@code he}, else AP; ports without HE load AP. */
	default boolean insert(boolean cartridge, boolean he) {
		return insert(cartridge);
	}

	/** Fires the loaded gun (CBC MountedBigCannonContraption.fireShot). True when a round left the barrel. */
	boolean fire();

	/** GV-11: {min, max} pitch (deg, up positive) the mount itself allows; null = unknown (the spec's table alone). */
	default double[] pitchRange() {
		return null;
	}
}

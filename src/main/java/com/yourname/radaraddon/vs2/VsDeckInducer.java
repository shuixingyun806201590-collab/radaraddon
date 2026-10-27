package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.vehicle.wheel.WheelBodyState;
import com.yourname.radaraddon.vehicle.wheel.WheelFrame;
import com.yourname.radaraddon.vehicle.wheel.WheelVec;
import java.util.concurrent.atomic.AtomicLong;
import javax.annotation.Nullable;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.LoadedServerShip;
import org.valkyrienskies.core.api.ships.PhysShip;
import org.valkyrienskies.core.api.ships.ShipForcesInducer;
import org.valkyrienskies.core.api.ships.properties.ShipTransform;

/**
 * EM-1"甲板船"侧：挂在有飞机站上来的船（航母 / 驳船 / 登陆舰）上，物理线程每步
 * ① 把本船刚体快照发布到 {@link DeckRegistry}（飞机的起落架按它把甲板本地的地形条带变到世界、算相对速度）；
 * ② 把飞机上一步投来的反作用力 / 力矩施加到本船（动量守恒；static 船 VS 本来就丢力，跳过）。
 * 顶层类；{@code setAttachment} 挂载（不进存档，船卸载即消失，起落架下一 tick 重新挂）。
 */
public final class VsDeckInducer implements ShipForcesInducer {
	private static final AtomicLong ERRORS = new AtomicLong();
	private transient volatile long shipId;

	public VsDeckInducer() {}

	@Nullable
	public static VsDeckInducer getOrCreate(@Nullable Object ship) {
		Object loaded = ship == null ? null : VS2ReflectionHelper.asLoadedServerShip(ship);
		if (!(loaded instanceof LoadedServerShip s)) return null;
		try {
			VsDeckInducer existing = s.getAttachment(VsDeckInducer.class);
			if (existing != null) return existing;
			VsDeckInducer created = new VsDeckInducer();
			created.shipId = VsPhysics.shipId(ship);
			s.setAttachment(VsDeckInducer.class, created);
			return created;
		} catch (Throwable t) {
			logOnce("attach", t);
			return null;
		}
	}

	@Override
	public void applyForces(PhysShip physShip) {
		long id = shipId;
		if (physShip == null || id <= 0) return;
		try {
			long now = System.nanoTime();
			WheelBodyState s = readBody(physShip);
			if (s != null) DeckRegistry.publish(id, s, now);
			double[] r = DeckRegistry.drainReaction(id);
			if (r == null || physShip.isStatic()) return;
			if (r[0] != 0 || r[1] != 0 || r[2] != 0) physShip.applyInvariantForce(new Vector3d(r[0], r[1], r[2]));
			if (r[3] != 0 || r[4] != 0 || r[5] != 0) physShip.applyInvariantTorque(new Vector3d(r[3], r[4], r[5]));
		} catch (Throwable t) {
			logOnce("applyForces", t);
		}
	}

	@Nullable
	private static WheelBodyState readBody(PhysShip physShip) {
		ShipTransform tf = physShip.getTransform();
		if (tf == null) return null;
		Vector3dc p = tf.getPositionInWorld(), ps = tf.getPositionInShip();
		Quaterniondc q = tf.getShipToWorldRotation();
		if (p == null || ps == null || q == null) return null;
		Vector3dc[] vw = VsWheelInducer.kinematics(physShip);
		WheelVec vel = vw == null ? WheelVec.ZERO : new WheelVec(vw[0].x(), vw[0].y(), vw[0].z());
		WheelVec omega = vw == null ? WheelVec.ZERO : new WheelVec(vw[1].x(), vw[1].y(), vw[1].z());
		double mass = VsWheelInducer.massOf(physShip, 1.0e6);
		return new WheelBodyState(new WheelVec(p.x(), p.y(), p.z()), new WheelVec(ps.x(), ps.y(), ps.z()),
				WheelFrame.fromQuaternion(q.x(), q.y(), q.z(), q.w()), vel, omega, mass);
	}

	private static void logOnce(String where, Throwable t) {
		if (ERRORS.getAndIncrement() < 5) System.err.println("[RadarDeck] " + where + " failed: " + t);
	}
}

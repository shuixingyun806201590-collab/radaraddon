package com.yourname.radaraddon.vehicle.wheel;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import com.yourname.radaraddon.bread.entity.Seat2Entity;
import com.yourname.radaraddon.client.TaxiKeySender;
import com.yourname.radaraddon.console.ConsoleSeatEntity;
import com.yourname.radaraddon.network.TaxiInputPacket;
import com.yourname.radaraddon.vs2.VsWheelInducer;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;

import static com.yourname.radaraddon.vehicle.wheel.TaxiInputState.*;

/** Offline tests using production classes, without a Minecraft world or client. */
public final class TaxiChecks {
	private static int checks;
	private static final WheelVec FWD = new WheelVec(0, 0, -1);

	private static void check(boolean ok, String label) {
		if (!ok) throw new AssertionError(label);
		checks++;
	}

	private static void near(double actual, double expected, String label) {
		check(Math.abs(actual - expected) < 1e-8, label + " got " + actual + ", expected " + expected);
	}

	private static void steering() {
		TaxiInputState t = new TaxiInputState();
		t.step(false, false, false, true, 0, 0.08);
		near(t.steer(), 0.096, "fine steering");
		t.step(false, false, false, true, 0, 0.32);
		near(t.steer(), 1, "full right at 400 ms");
		t.step(false, false, false, false, 0, 0.22);
		near(t.steer(), 0, "center by 220 ms");
		t.step(false, false, true, false, 0, 0.4);
		near(t.steer(), -1, "full left");
		t.step(false, false, false, true, 0, 0.2);
		near(t.steer(), 0, "reverse reaches center in 200 ms");
		t.step(false, false, false, true, 0, 0.2);
		near(t.steer(), 0.3375, "outbound slower");
		t.step(false, false, true, false, 0, 0.18);
		near(t.steer(), -0.096, "partial step across center");
		t.step(false, false, true, true, 0, 0.05);
		near(t.steer(), 0, "both directions");
	}

	private static void longitudinal() {
		TaxiInputState t = new TaxiInputState();
		t.step(true, false, false, false, 0, 0.05);
		near(t.targetSpeed(), 0.1, "gentle start");
		t.step(true, false, false, false, 0, 3);
		near(t.targetSpeed(), 6, "forward cap");
		for (int i = 0; i < 10; i++) {
			t.step(false, true, false, false, 8, 0.05);
			check(Double.isNaN(t.targetSpeed()), "no reverse under braking");
			near(t.brake(), Math.min(1, 0.6 + i * 0.05), "brake ramp");
		}
		for (double speed : new double[]{0.4, 0.2, -2}) {
			t.step(false, true, false, false, speed, 0.05);
			near(t.brake(), 0, "release before reversing");
			near(t.targetSpeed(), -3.5, "reverse");
		}
		for (boolean both : new boolean[]{true, false}) {
			t.step(both, both, false, false, 2, 0.05);
			check(t.steer() == 0 && t.brake() == 0 && Double.isNaN(t.targetSpeed()), "coast");
		}
	}

	private static WheelCommand gear(VsWheelInducer ind, long tick, double rpm) {
		WheelControls c = ind.controls(tick);
		return ind.gearCommand(GroundDriveOverride.command(null, tick, WheelKind.NOSE_GEAR,
				WheelVec.ZERO, FWD, c.brake(), c.steer(), 1, rpm, 3, 0, Double.NaN, 0));
	}

	private static void merging() throws Exception {
		VsWheelInducer ind = new VsWheelInducer();
		// Inject just the server input, bypassing the live ServerPlayer requirement.
		var field = VsWheelInducer.class.getDeclaredField("taxi");
		field.setAccessible(true);
		TaxiControl t = (TaxiControl) field.get(ind);
		t.input(FORWARD | RIGHT, 20);
		t.tick(20, 0, false);
		t.tick(20, 0, false);
		near(gear(ind, 20, 0).driveSpeed(), 0.1, "only once per tick");
		near(gear(ind, 20, 128).driveSpeed(), 0.1, "manual over Create");
		near(gear(ind, 20, 0).driveAccel(), 2, "taxi acceleration");
		check(!ind.gearCommand(new WheelCommand(0, 0, 0.5, Double.NaN, 2)).driving(), "folding gear");
		WheelCommand caster = ind.gearCommand(new WheelCommand(0, 0, 1, Double.NaN, 2, 0, 0.25));
		check(caster.caster() == 0.25 && caster.steer() == 0, "launch bar caster preserved");
		ind.hudBrake(true, 20);
		check(gear(ind, 20, 0).brake() == 1 && !gear(ind, 20, 0).driving(), "HUD brake wins");
		ind.hudBrake(false, 20);
		ind.toggleHudPark();
		check(gear(ind, 20, 128).brake() == 1 && !gear(ind, 20, 128).driving(), "park cuts even nose drive");
		ind.toggleHudPark();
		t.input(0, 21);
		t.tick(21, 3, false);
		check(!gear(ind, 21, 0).driving(), "released no drive");
		near(gear(ind, 21, 128).driveSpeed(), WheelTuning.driveSpeed(WheelKind.NOSE_GEAR, 128), "return Create");
		ind.bus().post(1, 22, 0, 9, 15, 0);
		t.tick(22, 3, false);
		near(gear(ind, 22, 0).steer(), -1, "redstone restored");
		t.input(BACK | RIGHT, 25);
		t.tick(25, 8, false);
		check(gear(ind, 25, 128).brake() == 0.6 && !gear(ind, 25, 128).driving(), "soft brake over shaft");
		t.tick(36, 8, false);
		check(gear(ind, 36, 0).steer() > 0 && gear(ind, 36, 0).brake() > 0, "still held");
		t.tick(37, 8, false);
		WheelCommand expired = gear(ind, 37, 0);
		check(!expired.driving() && expired.steer() == 0 && expired.brake() == 0, "timeout releases brake and turn");
		t.input(FORWARD, 38);
		t.tick(38, 0, false);
		t.tick(50, 0, false);
		check(!gear(ind, 50, 0).driving(), "timeout releases throttle");
		t.input(FORWARD, 51);
		t.tick(51, Double.NaN, false);
		check(!gear(ind, 51, 0).driving(), "no loaded gear");
		t.input(FORWARD, 52);
		t.tick(52, 0, false);
		t.input(FORWARD, 55);
		t.tick(65, 0, false);
		check(gear(ind, 65, 0).driving(), "heartbeat extends timeout");
		ind.toggleHudGearUp();
		t.tick(66, 0, ind.controls(66).retract());
		check(!gear(ind, 66, 0).driving(), "gear up");
		ind.toggleHudGearUp();
		ind.bus().post(1, 67, 15, 15, 0, 0);
		check(ind.controls(67).retract() && gear(ind, 67, 128).brake() == 1, "redstone retract and brake");
	}

	private static void client() {
		TaxiKeySender sender = new TaxiKeySender();
		check(TaxiSeat.standardSeat(SeatEntity.class) && TaxiSeat.standardSeat(Seat2Entity.class)
				&& TaxiSeat.standardSeat(ConsoleSeatEntity.class), "seat whitelist");
		check(sender.poll(RIGHT, TaxiSeat.standardSeat(AbstractContraptionEntity.class), true) == -1, "TEL excluded");
		check(sender.poll(FORWARD, true, false) == -1, "no gear");
		check(sender.poll(FORWARD, true, true) == FORWARD, "initial");
		check(sender.poll(FORWARD, true, true) == -1 && sender.poll(FORWARD, true, true) == -1
				&& sender.poll(FORWARD, true, true) == FORWARD, "heartbeat");
		check(sender.poll(LEFT, true, true) == LEFT, "immediate change");
		check(sender.poll(LEFT, false, true) == 0 && sender.poll(LEFT, false, true) == -1, "GUI or dismount releases once");
		check(sender.poll(BACK, true, true) == BACK && sender.poll(BACK, true, false) == 0, "lift off");
		check(sender.poll(RIGHT, true, true) == RIGHT && sender.poll(0, true, true) == 0, "key up");
		FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
		try {
			for (int flags = 0; flags <= MASK; flags++) {
				TaxiInputPacket.encode(new TaxiInputPacket(flags), buf);
				check(buf.readableBytes() == 1 && TaxiInputPacket.decode(buf).flags() == flags, "one byte roundtrip");
			}
		} finally {
			buf.release();
		}
	}

	private static void physics() {
		WheelVehicleSolver solver = new WheelVehicleSolver();
		var plane = new WheelBodyState(new WheelVec(0, 1.3, 0), WheelVec.ZERO, WheelFrame.IDENTITY,
				FWD.mul(8.2), WheelVec.ZERO, 5000);
		var deck = new WheelBodyState(WheelVec.ZERO, WheelVec.ZERO, WheelFrame.IDENTITY,
				FWD.mul(8), WheelVec.ZERO, 50000);
		long now = 10000000L;
		var ground = new WheelGround(0, 0, 0, -1, -1, new double[10], now);
		WheelSpec[] wheels = new WheelSpec[3];
		for (int i = 0; i < 3; i++) {
			var anchor = i == 0 ? new WheelVec(0, 0, -5) : new WheelVec(i == 1 ? 2 : -2, 0, 1);
			wheels[i] = new WheelSpec(i, anchor, FWD, i == 0 ? WheelKind.NOSE_GEAR : WheelKind.MAIN_GEAR,
					ground, WheelCommand.FREE, now, 1);
		}
		var decks = new WheelBodyState[]{deck, deck, deck};
		TaxiControl t = new TaxiControl();
		t.input(RIGHT, 0);
		for (int tick = 0; tick < 12; tick++) {
			if (tick == 8) t.input(0, tick);
			t.tick(tick, 0.2, false);
			wheels[0] = wheels[0].withCmd(t.merge(WheelCommand.FREE));
			var result = solver.step(plane, wheels, decks, 0.05, now);
			if (tick == 7) near(result.steerAngle()[0], WheelKind.NOSE_GEAR.steerLimit(6, 0.2), "actual full steering");
			if (tick == 11) near(result.steerAngle()[0], 0, "actual recenter");
		}
		near(solver.taxiForwardSpeed(), 0.2, "relative deck speed");
		t.input(BACK, 12);
		t.tick(12, solver.taxiForwardSpeed(), false);
		for (int i = 0; i < wheels.length; i++) wheels[i] = wheels[i].withCmd(t.merge(WheelCommand.FREE));
		check(solver.step(plane, wheels, decks, 0.05, now).force().dot(FWD) < 0, "real reverse force");
		t.input(FORWARD, 13);
		t.tick(13, solver.taxiForwardSpeed(), false);
		for (int i = 0; i < wheels.length; i++) wheels[i] = wheels[i].withCmd(t.merge(WheelCommand.FREE));
		check(solver.step(plane, wheels, decks, 0.05, now).force().dot(FWD) > 0, "real forward drive without shaft");
		solver.step(plane, wheels, null, 0.05, now);
		check(Double.isNaN(solver.taxiForwardSpeed()), "lost deck contact");
		for (int i = 0; i < wheels.length; i++) {
			wheels[i] = new WheelSpec(i, wheels[i].anchorShip(), FWD, WheelKind.STANDARD, ground, WheelCommand.FREE, now);
		}
		var car = new WheelBodyState(new WheelVec(0, 1, 0), WheelVec.ZERO, WheelFrame.IDENTITY, FWD, WheelVec.ZERO, 2000);
		check(solver.step(car, wheels, 0.05, now).contacts() > 0 && Double.isNaN(solver.taxiForwardSpeed()), "standard wheels alone");
	}

	public static void main(String[] args) throws Exception {
		steering();
		longitudinal();
		merging();
		physics();
		client();
		System.out.println("Taxi checks passed: " + checks);
	}
}

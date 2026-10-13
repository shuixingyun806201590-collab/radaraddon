package com.yourname.radaraddon.deadlystrike.learn;

/** One traced control and result seam. Not a claim that learning is attached. */
public final class DsLearnRow {

	public final DsLearnVehicle vehicle;
	public final String controller;
	public final String weapon;
	public final String result;
	/** True when the controller uses the launch method's boolean. */
	public final boolean spawnChecked;
	public final String sensor;

	public DsLearnRow(DsLearnVehicle vehicle, String controller, String weapon, String result,
			boolean spawnChecked, String sensor) {
		this.vehicle = vehicle;
		this.controller = controller;
		this.weapon = weapon;
		this.result = result;
		this.spawnChecked = spawnChecked;
		this.sensor = sensor;
	}
}

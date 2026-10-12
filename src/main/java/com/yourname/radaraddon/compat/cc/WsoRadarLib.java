package com.yourname.radaraddon.compat.cc;

import org.luaj.vm2.Globals;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;

/**
 * 把 {@code radar} 表装进控制学电脑的 LuaJ {@code Globals}。
 */
public final class WsoRadarLib {

	public static final String[] METHODS = {
			"snapshot",
			"getOwnShipId",
			"listSensors",
			"getSearchContacts",
			"getTrackStatus",
			"getLockTarget",
			"getLockedPos",
			"getAirborneStatus",
			"getStores",
			"getSelectedStore",
			"getGps",
			"getDesignation",
			"selectStore",
			"lock",
			"unlock",
			"setGps",
			"clearGps",
			"fire",
			"fireStore"
	};

	private WsoRadarLib() {}

	public static void install(WsoQuery query, Object globalsObj) {
		if (query == null || !(globalsObj instanceof Globals g)) return;
		LuaTable t = new LuaTable();
		for (String n : METHODS) {
			t.set(n, new WsoRadarFn(query, n));
		}
		g.set("radar", t);
		LuaValue pkg = g.get("package");
		if (!pkg.isnil()) {
			LuaValue loaded = pkg.get("loaded");
			if (!loaded.isnil()) loaded.set("radar", t);
		}
	}
}

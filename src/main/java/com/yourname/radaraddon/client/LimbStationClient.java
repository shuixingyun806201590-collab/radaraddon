package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.limb.LimbHelmetItem;
import com.yourname.radaraddon.limb.LimbStationRules;
import com.yourname.radaraddon.limb.LimbStationStatePacket;
import com.yourname.radaraddon.limb.LimbTentacleWheel;
import com.yourname.radaraddon.vs2.VsPhysics;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * LIMB-11 (client): the control helmet's view of its station - the last state the server sent (LimbStationStatePacket,
 * held LimbStationRules#FRESH_MS) and, while linked, what the crosshair is on (every client tick, past the station's own
 * ship: LimbTentacleClient#aim). The HUD and the keys read it. Top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class LimbStationClient {
	@Nullable
	private static LimbStationStatePacket state;
	private static long stateAt;
	private static net.minecraft.world.phys.Vec3 oldTip;
	static net.minecraft.world.phys.Vec3 tip(LimbStationStatePacket m) {
		if (m.focus<0 || m!=state) return null;
		var current=new net.minecraft.world.phys.Vec3(m.tipX,m.tipY,m.tipZ);
		if (oldTip==null) return current;
		return oldTip.lerp(current,Math.min(1,(Util.getMillis()-stateAt)/135.0));
	}
	private static net.minecraft.client.multiplayer.ClientLevel source;
	private static boolean fromSeat;

	private static BlockPos driverSeat() {
		var p = Minecraft.getInstance().player;
		return p != null && p.getVehicle() instanceof com.yourname.radaraddon.crew.CrewSeatEntity
				? com.yourname.radaraddon.limb.LimbSeat.cell(p) : null;
	}
	@Nullable
	private static LimbAimHit aim;

	private LimbStationClient() {}

	/** The server's state (LimbStationStatePacket#handle, client thread). */
	public static void accept(LimbStationStatePacket m) {
		BlockPos at = driverSeat();
		if (at != null && at.asLong() != m.station) return;
		if (state == null || state.station != m.station || source != Minecraft.getInstance().level) aim = null;
		oldTip = state!=null && m.focus>=0 && m.focus==state.focus && state.station==m.station
				&& source==Minecraft.getInstance().level && Util.getMillis()-stateAt<500 ? tip(state) : null;
		if (oldTip!=null && oldTip.distanceToSqr(m.tipX,m.tipY,m.tipZ)>100) oldTip=null;
		source = Minecraft.getInstance().level;
		fromSeat = at != null;
		state = m;
		stateAt = Util.getMillis();
	}

	/** LIMB-13: the station's tactical view the server sent while its screen is open (LimbStationViewPacket), and when. */
	@Nullable
	private static com.yourname.radaraddon.limb.LimbStationViewPacket view;
	private static long viewAt;

	public static void acceptView(com.yourname.radaraddon.limb.LimbStationViewPacket m) {
		view = m;
		viewAt = Util.getMillis();
	}

	/** The last view of station {@code pos} while fresh (null: none yet, another station's, or stale). */
	@Nullable
	public static com.yourname.radaraddon.limb.LimbStationViewPacket view(net.minecraft.core.BlockPos pos) {
		com.yourname.radaraddon.limb.LimbStationViewPacket v = view;
		return v != null && v.station == pos.asLong() && Util.getMillis() - viewAt <= LimbStationRules.FRESH_MS ? v : null;
	}

	/** The player wears a control helmet. */
	public static boolean wearing() {
		Minecraft mc = Minecraft.getInstance();
		return driverSeat() != null ? state() != null : mc.player != null && !LimbHelmetItem.worn(mc.player).isEmpty();
	}

	/** The last state while fresh and the helmet is on (null: none). */
	@Nullable
	public static LimbStationStatePacket state() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || source != mc.level || state == null || Util.getMillis() - stateAt > LimbStationRules.FRESH_MS) return null;
		BlockPos at = driverSeat();
		if (at != null) return fromSeat && at.asLong() == state.station ? state : null;
		if (fromSeat || LimbHelmetItem.worn(mc.player).isEmpty()) return null;
		BlockPos bound = LimbHelmetItem.station(LimbHelmetItem.worn(mc.player));
		return state.status != LimbStationRules.OK || bound != null && bound.asLong() == state.station ? state : null;
	}

	/** The link's status now (no fresh state: the helmet's own view - unbound or no word from the server yet). */
	public static int status() {
		LimbStationStatePacket s = state();
		if (s != null) {
			return s.status;
		}
		Minecraft mc = Minecraft.getInstance();
		return !wearing() ? LimbStationRules.NO_HELMET : LimbHelmetItem.station(LimbHelmetItem.worn(mc.player)) == null ? LimbStationRules.UNBOUND : LimbStationRules.GONE;
	}

	/** Linked: the helmet commands its station's ship now. */
	public static boolean linked() {
		return status() == LimbStationRules.OK;
	}

	/** What the crosshair is on (linked; null otherwise). */
	@Nullable
	public static LimbAimHit aim() {
		return linked() ? aim : null;
	}

	/** What the station's tentacles hold (LimbTentacleWheel HOLD_*: the most of them). */
	public static int hold() {
		LimbStationStatePacket s = state();
		int h = LimbTentacleWheel.HOLD_NONE;
		for (int i = 0; s != null && i < s.holds.length; i++) {
			h = Math.max(h, s.holds[i]);
		}
		return h;
	}

	/** The station's position (linked; null otherwise). */
	@Nullable
	public static BlockPos station() {
		LimbStationStatePacket s = state();
		return s == null || s.status != LimbStationRules.OK ? null : BlockPos.of(s.station);
	}

	@SubscribeEvent
	public static void onClientTick(TickEvent.ClientTickEvent e) {
		if (e.phase != TickEvent.Phase.END) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (source != mc.level) {
			state = null;
			source = null;
			view = null;
		}
		BlockPos st = station();
		if (mc.player == null || mc.level == null || st == null || state.tasks.length == 0) {
			aim = null;
			return;
		}
        refreshAim(mc);
    }
    private static long sampleTime=Long.MIN_VALUE;
    static LimbAimHit refreshAim(Minecraft mc){
        BlockPos st=station();
        if(st==null || mc.level==null || mc.player==null)return null;
        long time=mc.level.getGameTime();
        if(aim==null || sampleTime!=time){
            aim=LimbTentacleClient.aim(mc,mc.player,VsPhysics.shipId(VsPhysics.shipAt(mc.level,st)));
            sampleTime=time;
        }
        return aim;
	}
}

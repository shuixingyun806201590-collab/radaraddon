package com.yourname.radaraddon.client;

import com.yourname.radaraddon.limb.LimbSeat;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.limb.LimbDriveLogic;
import com.yourname.radaraddon.limb.LimbDriveNetwork;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * LIMB-5 (user 11-18 「那现在能否让驾驶员去操作了」): on a Create seat on a ship (no screen open), the movement keys the game
 * already reads (W / S, A / D, jump, sprint - no new key mappings) go to the server as LimbDriveLogic bits: when they change,
 * and every {@link #RESEND} ticks while any is held (the server lets them go after LimbDriveLogic#LEASE_TICKS without one);
 * all let go is sent once. The server decides whether this seat drives a walker (LimbDrive#receive). Top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class LimbDriveClient {
	/** Ticks between resends of held keys (as the turret seat's 8, TelGunnerClient). */
	static final int RESEND = 4;
	private static int last, seq, since;

	private LimbDriveClient() {}

	static boolean suspended(com.yourname.radaraddon.limb.LimbStationStatePacket state) {
		if (state==null) return false;
		for(int i=0;i<state.tasks.length;i++)
			if (state.tasks[i]==com.yourname.radaraddon.limb.LimbTentacle.TASK_HANG
					&& (state.roles[i]&com.yourname.radaraddon.limb.ClawGuide.BRACE)!=0) return true;
		return false;
	}

	@SubscribeEvent
	public static void suspensionKey(net.minecraftforge.client.event.InputEvent.Key event) {
		Minecraft mc=Minecraft.getInstance();
		if (mc.screen!=null || mc.player==null || LimbSeat.cell(mc.player)==null
				|| event.getAction()==0 || (event.getKey()!=81 && event.getKey()!=69)
				|| !suspended(LimbStationClient.state())) return;
		// Only drain the vanilla binding on the physical Q/E used in this mode.
		for (var binding:new net.minecraft.client.KeyMapping[]{mc.options.keyDrop,mc.options.keyInventory})
			if (binding.matches(event.getKey(),event.getScanCode())) while(binding.consumeClick()) {}
	}

	@SubscribeEvent
	public static void onClientTick(TickEvent.ClientTickEvent e) {
		if (e.phase != TickEvent.Phase.END) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		BlockPos at = LimbSeat.cell(p);
		int keys = at != null && mc.screen == null && mc.isWindowActive() && onShip(p, at) ? keys(p.input, mc) : 0;
		since++;
		if (mc.getConnection() == null) {
			last = 0;   // not connected (kicked, left): nothing to send to; the server lets the keys go after its lease
			return;
		}
		if (at!=null && (keys&15)!=0 && mc.screen==null && mc.isWindowActive() && onShip(p,at) && com.yourname.radaraddon.crew.client.CrewGunnerCam.active()
				&& !(net.minecraft.client.gui.screens.Screen.hasControlDown()
					&& (!mc.options.keySprint.isDown() || (keys&15)==0))
				&& !net.minecraft.client.gui.screens.Screen.hasAltDown()) keys |= 64;
		if (at!=null && mc.screen==null && mc.isWindowActive() && suspended(LimbStationClient.state())) {
			long window=mc.getWindow().getWindow();
			keys=128|(keys&15);
			if (com.mojang.blaze3d.platform.InputConstants.isKeyDown(window,69)) keys|=16;
			if (com.mojang.blaze3d.platform.InputConstants.isKeyDown(window,81)) keys|=32;
		}
		if (keys != last || keys != 0 && since >= RESEND) {
			LimbDriveNetwork.send(keys, ++seq);
            if (Boolean.getBoolean("radaraddon.limbTrace") && keys!=last)
                com.mojang.logging.LogUtils.getLogger().info("[limb-input] t={} seq={} bits={} attack={} sprint={} focus={}",
                    mc.level==null?-1:mc.level.getGameTime(), seq, keys, mc.options.keyAttack.isDown(),mc.options.keySprint.isDown(),mc.isWindowActive());
			last = keys;
			since = 0;
		}
	}

	/** The key bits of this tick's movement input (and the sprint key). */
	private static boolean pinnedCrew(Minecraft mc) {
        return mc.player!=null && mc.player.getVehicle() instanceof com.yourname.radaraddon.crew.CrewSeatEntity;
    }

    static int keys(Input in, Minecraft mc) {
		int k = 0;
		if (in != null) {
			k |= in.up && in.down ? LimbDriveLogic.W | LimbDriveLogic.S : in.forwardImpulse > 0.0F ? LimbDriveLogic.W : in.forwardImpulse < 0.0F ? LimbDriveLogic.S : 0;
			k |= in.leftImpulse > 0.0F ? LimbDriveLogic.A : in.leftImpulse < 0.0F ? LimbDriveLogic.D : 0;
			k |= in.jumping || mc.options.keyJump.isDown() ? LimbDriveLogic.JUMP : 0;
		}
		if (pinnedCrew(mc)) {
            // Crew cameras may consume the vanilla player's movement impulses.
            k=(mc.options.keyUp.isDown()?1:0)|(mc.options.keyDown.isDown()?2:0)
                    |(mc.options.keyLeft.isDown()?4:0)|(mc.options.keyRight.isDown()?8:0)
                    |(mc.options.keyJump.isDown()?16:0);
        }
        if ((k&15)!=0 && mc.options.keySprint.isDown()) k|=LimbDriveLogic.SPRINT;
		return k;
	}

	/** The seat is in a VS shipyard chunk (a ship's seat; false without VS). */
	private static boolean onShip(LocalPlayer seat, BlockPos at) {
		return VS2ReflectionHelper.isOfficialShipyardChunk(seat.level(), at.getX() >> 4, at.getZ() >> 4);
	}
}

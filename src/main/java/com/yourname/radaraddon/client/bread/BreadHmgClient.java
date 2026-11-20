package com.yourname.radaraddon.client.bread;

import com.yourname.radaraddon.bread.MianbaosModernwarfareMod;
import com.yourname.radaraddon.bread.block.BreadHmgFire;
import com.yourname.radaraddon.bread.entity.BreadHmgSeatEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlockEntities;
import com.yourname.radaraddon.bread.network.BreadHmgNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.client.settings.IKeyConflictContext;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraft.client.KeyMapping;
import com.mojang.blaze3d.platform.InputConstants;
import org.lwjgl.glfw.GLFW;

@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class BreadHmgClient {
	public static final KeyMapping RELOAD = new KeyMapping("key.radaraddon.bread_hmg_reload", new SeatOnly(), InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, "key.categories.misc");
	private static boolean attackWasDown;
	private static int attackTick;

	private BreadHmgClient() {}

	@SubscribeEvent
	public static void models(ModelEvent.RegisterAdditional event) {
		for (String n : new String[] {"heavymachinegun", "heavymachinegun_2", "heavymachinegun_3"}) {
			event.register(new ResourceLocation("radaraddon", "block/" + n + "_gun"));
			event.register(new ResourceLocation("radaraddon", "block/" + n + "_box"));
		}
	}

	@SubscribeEvent
	public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
		event.registerBlockEntityRenderer((net.minecraft.world.level.block.entity.BlockEntityType) MianbaosModernwarfareModBlockEntities.HEAVYMACHINEGUN.get(), BreadHmgRenderer::new);
		event.registerBlockEntityRenderer((net.minecraft.world.level.block.entity.BlockEntityType) MianbaosModernwarfareModBlockEntities.HEAVYMACHINEGUN_2.get(), BreadHmgRenderer::new);
		event.registerBlockEntityRenderer((net.minecraft.world.level.block.entity.BlockEntityType) MianbaosModernwarfareModBlockEntities.HEAVYMACHINEGUN_3.get(), BreadHmgRenderer::new);
	}

	@SubscribeEvent
	public static void keys(RegisterKeyMappingsEvent event) { event.register(RELOAD); }

	public static boolean seated() {
		Player p = Minecraft.getInstance().player;
		return p != null && p.getVehicle() instanceof BreadHmgSeatEntity;
	}

	@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
	public static class Game {
		@SubscribeEvent
		public static void click(InputEvent.InteractionKeyMappingTriggered event) {
			if (!seated()) return;
			if (event.isAttack() || event.isUseItem()) {
				event.setCanceled(true);
				event.setSwingHand(false);
			}
		}

		@SubscribeEvent
		public static void tick(TickEvent.ClientTickEvent event) {
			if (event.phase != TickEvent.Phase.END || !seated()) { attackWasDown = false; return; }
			Minecraft mc = Minecraft.getInstance();
			BreadHmgSeatEntity seat = (BreadHmgSeatEntity) mc.player.getVehicle();
			boolean down = mc.options.keyAttack.isDown();
			if (down && (!attackWasDown || attackTick++ % 5 == 0)) {
				MianbaosModernwarfareMod.PACKET_HANDLER.sendToServer(new BreadHmgNetwork.BreadHmgTriggerPacket(seat.gun(), true));
			} else if (!down && attackWasDown) {
				MianbaosModernwarfareMod.PACKET_HANDLER.sendToServer(new BreadHmgNetwork.BreadHmgTriggerPacket(seat.gun(), false));
			}
			attackWasDown = down;
			if (RELOAD.consumeClick()) {
				MianbaosModernwarfareMod.PACKET_HANDLER.sendToServer(new BreadHmgNetwork.BreadHmgReloadPacket(seat.gun()));
			}
		}

		@SubscribeEvent
		public static void fov(ViewportEvent.ComputeFov event) {
			if (seated() && Minecraft.getInstance().options.keyUse.isDown()) event.setFOV(event.getFOV() * 0.6);
		}

		@SubscribeEvent
		public static void hud(RenderGuiOverlayEvent.Post event) {
			if (!seated()) return;
			Minecraft mc = Minecraft.getInstance();
			if (!(mc.player.getVehicle() instanceof BreadHmgSeatEntity seat)) return;
			if (!(mc.level.getBlockEntity(seat.gun()) instanceof com.yourname.radaraddon.bread.block.entity.HeavymachinegunBlockEntity gun)) return;
			int spare = 0;
			for (int i = 0; i < gun.getContainerSize(); i++) if (BreadHmgFire.isAmmo(gun.getItem(i))) spare += gun.getItem(i).getCount();
			for (int i = 0; i < mc.player.getInventory().getContainerSize(); i++) if (BreadHmgFire.isAmmo(mc.player.getInventory().getItem(i))) spare += mc.player.getInventory().getItem(i).getCount();
			String text = "弹链 " + gun.belt() + " / 100 · 备弹 " + spare;
			event.getGuiGraphics().drawString(mc.font, Component.literal(text), event.getWindow().getGuiScaledWidth() / 2 - mc.font.width(text) / 2, event.getWindow().getGuiScaledHeight() - 50, 0xFFFFFF);
		}
	}

	private static final class SeatOnly implements IKeyConflictContext {
		@Override public boolean isActive() { return seated(); }
		@Override public boolean conflicts(IKeyConflictContext other) { return false; }
	}
}

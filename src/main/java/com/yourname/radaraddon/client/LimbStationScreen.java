package com.yourname.radaraddon.client;

import com.yourname.radaraddon.client.screen.RadarGuiTheme;
import com.yourname.radaraddon.client.screen.RadarWorkstationUi;
import com.yourname.radaraddon.limb.LimbBaseBlockEntity;
import com.yourname.radaraddon.limb.LimbDriveNetwork;
import com.yourname.radaraddon.limb.LimbStationBlockEntity;
import com.yourname.radaraddon.limb.LimbStationMenu;
import com.yourname.radaraddon.limb.LimbStationPacket;
import com.yourname.radaraddon.limb.LimbStationRules;
import com.yourname.radaraddon.limb.LimbTentacleWheel;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.function.BooleanSupplier;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.controls.KeyBindsScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * LIMB-11 (user 11-18 「里面的gui …… 自定义 …… 快捷键设置 …… 挥摆力度 攻击力度 抓取目标筛选 类似于近防炮的拦截」): the limb
 * control station's screen in the mod's workstation style (RadarWorkstationUi frame and group boxes, RadarGuiTheme buttons).
 * The ship (on a ship or not - only on a ship does it work; its legs and tentacles), the control helmet (who holds the
 * working one; take a new one - the old ones stop working), the tentacles' settings (swing, attack, stand-by pose), the
 * automatic grab (hostile mobs / players with PvP / aircraft that are not friends), and the helmet's keys (rebind: the
 * game's Controls). Settings go to the server (LimbStationPacket; clamped there) and come back with the block. Top-level
 * class.
 */
public final class LimbStationScreen extends AbstractContainerScreen<LimbStationMenu> {
	private static final int W = 400, H = 238;   // fits 240 (720 p at GUI scale 3; 252 was cut off top and bottom)
	@Nullable
	private Button issue;
	private int legs, tentacles;
	private boolean onShip;
	private long countedAt;
	/** LIMB-13: the tactical page shown (LimbStationScope), not the controls; the controls' widgets (hidden on it). */
	private boolean tactical;
	private final java.util.List<net.minecraft.client.gui.components.AbstractWidget> controls = new java.util.ArrayList<>();

	public LimbStationScreen(LimbStationMenu menu, Inventory inv, Component title) {
		super(menu, inv, title);
	}

	@Nullable
	private LimbStationBlockEntity be() {
		return minecraft != null && minecraft.level != null && minecraft.level.getBlockEntity(menu.pos()) instanceof LimbStationBlockEntity b ? b : null;
	}

	@Override
	protected void init() {
		imageWidth = W;
		imageHeight = H;
		super.init();
		int x = leftPos, y = topPos, half = imageWidth / 2;
		// the helmet
		issue = addRenderableWidget(new RadarGuiTheme.PrimaryButton(x + 12, y + 96, half - 24, 16, Component.translatable("message.radaraddon.limb_station.gui.issue"),
				b -> send(LimbStationPacket.ISSUE, 0)));
		// the settings
		int rx = x + half + 8, rw = half - 20;
		addRenderableWidget(new RadarGuiTheme.StyledButton(rx + rw - 44, y + 28, 20, 14, Component.literal("-"),
				b -> send(LimbStationPacket.SWING, (be() == null ? 100 : be().swing()) - LimbStationRules.PCT_STEP)));
		addRenderableWidget(new RadarGuiTheme.StyledButton(rx + rw - 22, y + 28, 20, 14, Component.literal("+"),
				b -> send(LimbStationPacket.SWING, (be() == null ? 100 : be().swing()) + LimbStationRules.PCT_STEP)));
		addRenderableWidget(new RadarGuiTheme.StyledButton(rx + rw - 44, y + 45, 20, 14, Component.literal("-"),
				b -> send(LimbStationPacket.ATTACK, (be() == null ? 100 : be().attack()) - LimbStationRules.PCT_STEP)));
		addRenderableWidget(new RadarGuiTheme.StyledButton(rx + rw - 22, y + 45, 20, 14, Component.literal("+"),
				b -> send(LimbStationPacket.ATTACK, (be() == null ? 100 : be().attack()) + LimbStationRules.PCT_STEP)));
		addRenderableWidget(new RadarGuiTheme.StyledButton(rx + rw - 64, y + 62, 62, 14, Component.empty(),
				b -> send(LimbStationPacket.STANDBY, ((be() == null ? 0 : be().standby()) + 1) % LimbStationRules.STANDBY_STYLES)) {
			@Override
			public Component getMessage() {
				return Component.translatable("message.radaraddon.limb_station.standby." + (be() == null ? 0 : be().standby()));
			}
		});
		// the automatic grab (近防)
		int[] bits = {LimbStationRules.AUTO_MOBS, LimbStationRules.AUTO_PLAYERS, LimbStationRules.AUTO_CRAFT};
		String[] keys = {"mobs", "players", "craft"};
		for (int i = 0; i < 3; i++) {
			int bit = bits[i];
			BooleanSupplier on = () -> be() != null && (be().auto() & bit) != 0;
			addRenderableWidget(new RadarGuiTheme.SelectableButton(rx + 6, y + 94 + 16 * i, rw - 12, 15,
					Component.translatable("message.radaraddon.limb_station.auto." + keys[i]), b -> send(LimbStationPacket.AUTO, (be() == null ? 0 : be().auto()) ^ bit), on));
		}
		// the keys
		addRenderableWidget(new RadarGuiTheme.StyledButton(x + imageWidth - 92, y + imageHeight - 24, 80, 16,
				Component.translatable("message.radaraddon.limb_station.gui.rebind"), b -> minecraft.setScreen(new KeyBindsScreen(this, minecraft.options))));
		controls.clear();
		for (net.minecraft.client.gui.components.events.GuiEventListener l : children()) {
			if (l instanceof net.minecraft.client.gui.components.AbstractWidget w) {
				controls.add(w);
			}
		}
		addRenderableWidget(new RadarGuiTheme.StyledButton(x+imageWidth-194,y+2,62,12,Component.literal("步态 / 分工"),
                b->com.yourname.radaraddon.limb.LimbStudioPacket.send(0,new net.minecraft.nbt.CompoundTag())));
        // LIMB-13: the pages - the controls, the tactical view
		addRenderableWidget(new RadarGuiTheme.SelectableButton(x + imageWidth - 128, y + 2, 58, 12, Component.translatable("message.radaraddon.limb_station.view.tab_controls"),
				b -> tactical = false, () -> !tactical));
		addRenderableWidget(new RadarGuiTheme.SelectableButton(x + imageWidth - 66, y + 2, 58, 12, Component.translatable("message.radaraddon.limb_station.view.tab_tactical"),
				b -> tactical = true, () -> tactical));
	}

	/** LIMB-13: open on the tactical page (the real-client scene's shot; a player clicks its tab). */
	public void showTactical(boolean on) {
		tactical = on;
	}

	/** The tactical page's area. */
	private int[] page() {
		return new int[] {leftPos + 6, topPos + 20, imageWidth - 12, imageHeight - 26};
	}

	private void send(int op, int value) {
		LimbDriveNetwork.CHANNEL.sendToServer(new LimbStationPacket(op, menu.pos(), value));
	}

	/** The ship's legs and tentacles (client block entities on the station's ship), twice a second. */
	private void count() {
		long now = net.minecraft.Util.getMillis();
		if (now - countedAt < 500L || minecraft == null || minecraft.level == null) {
			return;
		}
		countedAt = now;
		BlockPos at = menu.pos();
		Object ship = VsPhysics.shipAt(minecraft.level, at);
		onShip = ship != null;
		long id = VsPhysics.shipId(ship);
		legs = 0;
		tentacles = 0;
		if (!onShip) {
			return;
		}
		for (int cx = (at.getX() - 64) >> 4; cx <= (at.getX() + 64) >> 4; cx++) {
			for (int cz = (at.getZ() - 64) >> 4; cz <= (at.getZ() + 64) >> 4; cz++) {
				LevelChunk c = minecraft.level.getChunkSource().getChunk(cx, cz, false);
				if (c == null) {
					continue;
				}
				for (BlockEntity e : c.getBlockEntities().values()) {
					if (e instanceof LimbBaseBlockEntity b && b.assembled() && VsPhysics.shipId(VsPhysics.shipAt(minecraft.level, b.getBlockPos())) == id) {
						if (b.tentacle()) {
							tentacles++;
						} else {
							legs++;
						}
					}
				}
			}
		}
	}

	@Override
	public void render(GuiGraphics g, int mx, int my, float pt) {
		renderBackground(g);
		count();
		int x = leftPos, y = topPos, half = imageWidth / 2;
		RadarWorkstationUi.drawMilFrame(g, x, y, imageWidth, imageHeight);
		g.drawString(font, title, x + 8, y + 4, RadarWorkstationUi.MIL_PHOS, false);
		for (net.minecraft.client.gui.components.AbstractWidget w : controls) {
			w.visible = !tactical;
		}
		if (tactical) {
			int[] p = page();
			com.yourname.radaraddon.limb.LimbStationViewPacket v = LimbStationClient.view(menu.pos());
			int hover = LimbStationScope.armAt(v, p[0], p[1], p[2], p[3], mx, my);
			LimbStationScope.draw(g, font, v, p[0], p[1], p[2], p[3], hover, net.minecraft.Util.getMillis() / 1000.0);
			super.render(g, mx, my, pt);
			renderTooltip(g, mx, my);
			return;
		}
		LimbStationBlockEntity be = be();
		// the ship
		RadarWorkstationUi.drawGroupBox(g, font, x + 6, y + 20, half - 12, 58, tr("gui.ship"));
		g.drawString(font, tr(onShip ? "gui.on_ship" : "gui.off_ship"), x + 12, y + 28, onShip ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_WARN, false);
		g.drawString(font, Component.translatable("message.radaraddon.limb_station.gui.legs", legs).getString(), x + 12, y + 40, RadarWorkstationUi.MIL_TEXT, false);
		g.drawString(font, Component.translatable("message.radaraddon.limb_station.gui.tentacles", tentacles).getString(), x + 12, y + 52, RadarWorkstationUi.MIL_TEXT, false);
		if (!onShip) {
			g.drawString(font, tr("gui.place_on_ship"), x + 12, y + 64, RadarWorkstationUi.MIL_MUTED, false);
		}
		// the helmet
		RadarWorkstationUi.drawGroupBox(g, font, x + 6, y + 84, half - 12, 60, tr("gui.helmet"));
		String holder = be == null || be.holder().isEmpty() ? tr("gui.no_holder") : Component.translatable("message.radaraddon.limb_station.gui.holder", be.holder()).getString();
		g.drawString(font, holder, x + 12, y + 115, RadarWorkstationUi.MIL_TEXT, false);
		// wrapped inside the box (real client 11-19: one line ran on into the right-hand column)
		java.util.List<net.minecraft.util.FormattedCharSequence> unique = font.split(Component.literal(tr("gui.unique")), half - 24);
		for (int i = 0; i < Math.min(2, unique.size()); i++) {
			g.drawString(font, unique.get(i), x + 12, y + 125 + 9 * i, RadarWorkstationUi.MIL_MUTED, false);   // the box ends at y + 144
		}
		// the settings
		int rx = x + half + 8, rw = half - 20;
		RadarWorkstationUi.drawGroupBox(g, font, rx - 2, y + 20, rw + 4, 58, tr("gui.settings"));
		g.drawString(font, Component.translatable("message.radaraddon.limb_station.gui.swing", be == null ? 100 : be.swing()).getString(), rx + 4, y + 31, RadarWorkstationUi.MIL_TEXT, false);
		g.drawString(font, Component.translatable("message.radaraddon.limb_station.gui.attack", be == null ? 100 : be.attack()).getString(), rx + 4, y + 48, RadarWorkstationUi.MIL_TEXT, false);
		g.drawString(font, tr("gui.standby"), rx + 4, y + 65, RadarWorkstationUi.MIL_TEXT, false);
		RadarWorkstationUi.drawGroupBox(g, font, rx - 2, y + 84, rw + 4, 60, tr("gui.auto"));
		// the keys
		RadarWorkstationUi.drawGroupBox(g, font, x + 6, y + 150, imageWidth - 12, 10 * ((LimbTentacleWheel.KEY_COUNT + 1) / 2) + 8, tr("gui.keys"));
		int col = (imageWidth - 24) / 2;
		for (int i = 0; i < LimbTentacleWheel.KEY_COUNT; i++) {
			// the short names (the Controls screen's own carry "Tentacles: ..." and ran past the column)
			String line = "[" + LimbHelmetKeys.KEYS[i].getTranslatedKeyMessage().getString() + "] "
					+ Component.translatable("message.radaraddon.limb_station.key." + LimbTentacleWheel.KEY_NAMES[i]).getString();
			g.drawString(font, font.plainSubstrByWidth(line, col - 6), x + 12 + (i % 2) * col, y + 158 + (i / 2) * 10, RadarWorkstationUi.MIL_TEXT, false);
		}
		if (issue != null) {
			issue.active = onShip;   // the server refuses off a ship too
		}
		super.render(g, mx, my, pt);
		renderTooltip(g, mx, my);
	}

	private static String tr(String key) {
		return Component.translatable("message.radaraddon.limb_station." + key).getString();
	}

	@Override
	protected void renderBg(GuiGraphics g, float pt, int mx, int my) {
	}

	@Override
	protected void renderLabels(GuiGraphics g, int mx, int my) {
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}

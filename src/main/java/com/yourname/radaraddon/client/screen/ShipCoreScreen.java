package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.ai.ship.ShipMode;
import com.yourname.radaraddon.ai.ship.ShipOrder;
import com.yourname.radaraddon.ai.ship.ShipRoe;
import com.yourname.radaraddon.menu.ShipCoreData;
import com.yourname.radaraddon.menu.ShipCoreMenu;
import com.yourname.radaraddon.network.ExtNetwork;
import com.yourname.radaraddon.network.ShipCoreCommandPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * The ship AI core's screen (SH-3; the radar workstation look, RadarWorkstationUi / RadarGuiTheme): left, the hull's state (AI, course and
 * speed, mode, target, guns, missiles, IFF); right, the owner's orders (patrol / follow / go to / hold), rules of engagement, patrol radius,
 * the GOTO point, the patrol centre, the switches. Buttons send ShipCoreCommandPacket; the numbers come down as container data. Only the
 * owner or an operator may press (the server refuses anyone else; the buttons are greyed for them). Top-level class.
 */
public class ShipCoreScreen extends AbstractContainerScreen<ShipCoreMenu> {
	private static final int W = 300, H = 236, LEFT = 10, RIGHT = 150;
	private EditBox xBox, zBox;
	private Button[] orders, roes;
	private Button onBtn, unsetBtn, claimBtn, gotoBtn, centreBtn, radMinus, radPlus, draftMinus, draftPlus;

	public ShipCoreScreen(ShipCoreMenu menu, Inventory inv, Component title) {
		super(menu, inv, title);
		this.imageWidth = W;
		this.imageHeight = H;
		this.inventoryLabelY = 10000;
		this.titleLabelY = 10000;
	}

	@Override
	protected void init() {
		super.init();
		int x = leftPos + RIGHT, y = topPos + 30;
		orders = new Button[ShipOrder.values().length];
		for (int i = 0; i < orders.length; i++) {
			final int ord = i;
			orders[i] = addRenderableWidget(new RadarGuiTheme.StyledButton(x + (i % 2) * 70, y + (i / 2) * 20, 66, 18,
					Component.literal(ShipOrder.values()[i].label), b -> send(ShipCoreCommandPacket.F_ORDER, ord, 0, 0)));
		}
		y += 46;
		roes = new Button[ShipRoe.values().length];
		for (int i = 0; i < roes.length; i++) {
			final int ord = i;
			roes[i] = addRenderableWidget(new RadarGuiTheme.StyledButton(x + i * 46, y, 44, 18,
					Component.literal(ShipRoe.values()[i].label), b -> send(ShipCoreCommandPacket.F_ROE, ord, 0, 0)));
		}
		y += 26;
		radMinus = addRenderableWidget(new RadarGuiTheme.StyledButton(x + 60, y, 18, 18, Component.literal("-"),
				b -> send(ShipCoreCommandPacket.F_RADIUS, menu.get(ShipCoreData.RADIUS) - 100, 0, 0)));
		radPlus = addRenderableWidget(new RadarGuiTheme.StyledButton(x + 118, y, 18, 18, Component.literal("+"),
				b -> send(ShipCoreCommandPacket.F_RADIUS, menu.get(ShipCoreData.RADIUS) + 100, 0, 0)));
		y += 22;
		draftMinus = addRenderableWidget(new RadarGuiTheme.StyledButton(x + 60, y, 18, 18, Component.literal("-"),
				b -> send(ShipCoreCommandPacket.F_DRAFT, menu.get(ShipCoreData.DRAFT) - 5, 0, 0)));
		draftPlus = addRenderableWidget(new RadarGuiTheme.StyledButton(x + 118, y, 18, 18, Component.literal("+"),
				b -> send(ShipCoreCommandPacket.F_DRAFT, menu.get(ShipCoreData.DRAFT) + 5, 0, 0)));
		y += 24;
		xBox = box(x + 14, y, 44, String.valueOf(menu.get(ShipCoreData.GOAL_SET) != 0 ? menu.getInt(ShipCoreData.GOAL_X_HI, ShipCoreData.GOAL_X_LO) : 0));
		zBox = box(x + 72, y, 44, String.valueOf(menu.get(ShipCoreData.GOAL_SET) != 0 ? menu.getInt(ShipCoreData.GOAL_Z_HI, ShipCoreData.GOAL_Z_LO) : 0));
		gotoBtn = addRenderableWidget(new RadarGuiTheme.PrimaryButton(x + 120, y - 1, 20, 18, Component.literal("→"), b -> sendGoal()));
		y += 24;
		centreBtn = addRenderableWidget(new RadarGuiTheme.StyledButton(x, y, 138, 18,
				Component.translatable("gui.radaraddon.ship_ai_core.centre_here"), b -> send(ShipCoreCommandPacket.F_CENTRE_HERE, 0, 0, 0)));
		y += 22;
		onBtn = addRenderableWidget(new RadarGuiTheme.StyledButton(x, y, 66, 18, Component.empty(),
				b -> send(ShipCoreCommandPacket.F_ON, menu.get(ShipCoreData.ON) != 0 ? 0 : 1, 0, 0)));
		unsetBtn = addRenderableWidget(new RadarGuiTheme.StyledButton(x + 72, y, 66, 18, Component.empty(),
				b -> send(ShipCoreCommandPacket.F_UNSET, menu.get(ShipCoreData.UNSET) != 0 ? 0 : 1, 0, 0)));
		claimBtn = addRenderableWidget(new RadarGuiTheme.StyledButton(leftPos + LEFT, topPos + H - 26, 120, 18,
				Component.translatable("gui.radaraddon.ship_ai_core.claim"), b -> send(ShipCoreCommandPacket.F_CLAIM, 0, 0, 0)));
	}

	private EditBox box(int x, int y, int w, String value) {
		EditBox b = new EditBox(this.font, x, y, w, 16, Component.empty());
		b.setMaxLength(9);
		b.setFilter(s -> s.matches("-?[0-9]*") || s.isEmpty());
		b.setValue(value);
		addRenderableWidget(b);
		return b;
	}

	private void sendGoal() {
		int gx, gz;
		try {
			gx = Integer.parseInt(xBox.getValue().trim());
			gz = Integer.parseInt(zBox.getValue().trim());
		} catch (NumberFormatException e) {
			return;
		}
		send(ShipCoreCommandPacket.F_GOAL, 0, gx, gz);
		send(ShipCoreCommandPacket.F_ORDER, ShipOrder.GOTO.ordinal(), 0, 0);
	}

	private void send(int field, int value, int x, int z) {
		ExtNetwork.sendToServer(new ShipCoreCommandPacket(menu.getBlockPos(), field, value, x, z));
	}

	@Override
	protected void containerTick() {
		super.containerTick();
		boolean edit = menu.get(ShipCoreData.MAY_EDIT) != 0;
		int order = menu.get(ShipCoreData.ORDER), roe = menu.get(ShipCoreData.ROE);
		for (int i = 0; i < orders.length; i++) orders[i].active = edit && i != order;
		for (int i = 0; i < roes.length; i++) roes[i].active = edit && i != roe;
		radMinus.active = edit;
		radPlus.active = edit;
		draftMinus.active = edit;
		draftPlus.active = edit;
		gotoBtn.active = edit;
		centreBtn.active = edit;
		onBtn.active = edit;
		unsetBtn.active = edit;
		onBtn.setMessage(Component.translatable(menu.get(ShipCoreData.ON) != 0 ? "gui.radaraddon.ship_ai_core.on" : "gui.radaraddon.ship_ai_core.off"));
		unsetBtn.setMessage(Component.translatable(menu.get(ShipCoreData.UNSET) != 0 ? "gui.radaraddon.ship_ai_core.unset_on" : "gui.radaraddon.ship_ai_core.unset_off"));
		claimBtn.visible = menu.get(ShipCoreData.OWNER_SET) == 0;
	}

	@Override
	public void render(GuiGraphics g, int mx, int my, float pt) {
		this.renderBackground(g);
		RadarWorkstationUi.drawMilFrame(g, leftPos, topPos, imageWidth, imageHeight);
		g.drawCenteredString(font, Component.translatable("block.radaraddon.ship_ai_core"), leftPos + imageWidth / 2, topPos + 6, RadarWorkstationUi.MIL_PHOS);
		int x = leftPos + LEFT, y = topPos + 22;
		int flown = menu.get(ShipCoreData.FLOWN);
		String state = Component.translatable("gui.radaraddon.ship_ai_core.flown" + flown).getString();
		g.drawString(font, state, x, y, flown == ShipCoreData.FLOWN_YES ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_AMBER, false);
		y += 14;
		int heading = menu.get(ShipCoreData.HEADING);
		line(g, x, y, "gui.radaraddon.ship_ai_core.course", heading < 0 ? "-" : heading + "° / " + String.format("%.1f", menu.get(ShipCoreData.SPEED10) / 10.0) + " m/s");
		y += 12;
		int mode = menu.get(ShipCoreData.MODE);
		line(g, x, y, "gui.radaraddon.ship_ai_core.mode", mode <= 0 || mode > ShipMode.values().length ? "-" : ShipMode.values()[mode - 1].label);
		y += 12;
		int tk = menu.get(ShipCoreData.TARGET_KIND);
		String target = tk == ShipCoreData.T_NONE ? Component.translatable("gui.radaraddon.ship_ai_core.none").getString()
				: Component.translatable(tk == ShipCoreData.T_SHIP ? "gui.radaraddon.ship_ai_core.t_ship" : "gui.radaraddon.ship_ai_core.t_player").getString()
				+ " " + menu.get(ShipCoreData.TARGET_DIST) + " m";
		line(g, x, y, "gui.radaraddon.ship_ai_core.target", target);
		y += 12;
		int air = menu.get(ShipCoreData.AIR_DIST);
		line(g, x, y, "gui.radaraddon.ship_ai_core.air", air <= 0 ? Component.translatable("gui.radaraddon.ship_ai_core.none").getString() : air + " m");
		y += 12;
		line(g, x, y, "gui.radaraddon.ship_ai_core.guns", menu.get(ShipCoreData.GUNS) + " / " + menu.get(ShipCoreData.GUNS_LOADED) + " / " + menu.get(ShipCoreData.GUNS_LAID)
				+ " (" + menu.get(ShipCoreData.SHOTS) + ")");
		y += 12;
		line(g, x, y, "gui.radaraddon.ship_ai_core.missiles", menu.get(ShipCoreData.ASM) + " / " + menu.get(ShipCoreData.SAM));
		y += 12;
		int iff = menu.get(ShipCoreData.OWN_IFF);
		line(g, x, y, "gui.radaraddon.ship_ai_core.iff", iff == 0 ? Component.translatable("gui.radaraddon.ship_ai_core.none").getString() : String.format("%04d", iff));
		y += 12;
		if (menu.get(ShipCoreData.ATTACKED) != 0) {
			g.drawString(font, Component.translatable("gui.radaraddon.ship_ai_core.attacked"), x, y, RadarWorkstationUi.MIL_WARN, false);
		}
		y += 12;
		boolean cs = menu.get(ShipCoreData.CENTRE_SET) != 0;
		line(g, x, y, "gui.radaraddon.ship_ai_core.centre", cs ? menu.getInt(ShipCoreData.CX_HI, ShipCoreData.CX_LO) + ", " + menu.getInt(ShipCoreData.CZ_HI, ShipCoreData.CZ_LO) : "-");
		y += 12;
		boolean gs = menu.get(ShipCoreData.GOAL_SET) != 0;
		line(g, x, y, "gui.radaraddon.ship_ai_core.goal", gs ? menu.getInt(ShipCoreData.GOAL_X_HI, ShipCoreData.GOAL_X_LO) + ", " + menu.getInt(ShipCoreData.GOAL_Z_HI, ShipCoreData.GOAL_Z_LO) : "-");
		y += 12;
		int sub = menu.get(ShipCoreData.SUBMERSION);
		line(g, x, y, "gui.radaraddon.ship_ai_core.buoyancy", sub < 0 ? "-" : sub + " % / ×" + String.format("%.1f", menu.get(ShipCoreData.BUOY_FACTOR10) / 10.0));

		int rx = leftPos + RIGHT;
		g.drawString(font, Component.translatable("gui.radaraddon.ship_ai_core.order"), rx, topPos + 20, RadarWorkstationUi.MIL_MUTED, false);
		g.drawString(font, Component.translatable("gui.radaraddon.ship_ai_core.roe"), rx, topPos + 66, RadarWorkstationUi.MIL_MUTED, false);
		g.drawString(font, Component.translatable("gui.radaraddon.ship_ai_core.radius"), rx, topPos + 107, RadarWorkstationUi.MIL_MUTED, false);
		g.drawCenteredString(font, menu.get(ShipCoreData.RADIUS) + " m", rx + 98, topPos + 107, RadarWorkstationUi.MIL_TEXT);
		g.drawString(font, Component.translatable("gui.radaraddon.ship_ai_core.draft"), rx, topPos + 129, RadarWorkstationUi.MIL_MUTED, false);
		g.drawCenteredString(font, menu.get(ShipCoreData.DRAFT) + " %", rx + 98, topPos + 129, RadarWorkstationUi.MIL_TEXT);
		g.drawString(font, "X", rx + 4, topPos + 152, RadarWorkstationUi.MIL_MUTED, false);
		g.drawString(font, "Z", rx + 62, topPos + 152, RadarWorkstationUi.MIL_MUTED, false);
		super.render(g, mx, my, pt);
	}

	private void line(GuiGraphics g, int x, int y, String key, String value) {
		String label = Component.translatable(key).getString();
		g.drawString(font, label, x, y, RadarWorkstationUi.MIL_MUTED, false);
		g.drawString(font, value, x + 58, y, RadarWorkstationUi.MIL_TEXT, false);
	}

	@Override
	protected void renderBg(GuiGraphics g, float pt, int mx, int my) {
	}

	@Override
	protected void renderLabels(GuiGraphics g, int mx, int my) {
	}
}

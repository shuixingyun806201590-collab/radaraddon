package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.ai.AiMissileKind;
import com.yourname.radaraddon.menu.AIMissileMenu;
import com.yourname.radaraddon.network.AiMissileConfigPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.RequestSyncPacket;
import com.yourname.radaraddon.network.TestFirePacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

public class AIMissileScreen extends AbstractContainerScreen<AIMissileMenu> {
	private int kindId = 0;
	private float hePower = 12.0F;
	private int lockTicks = 60;
	private double minRange = 80;
	private double maxRange = 1200;
	private int cooldownTicks = 1200;
	private int salvo = 1;
	private boolean vls = false;
	private boolean seaSkimming = false;
	private int status = 0;
	private int cooldownLeft = 0;
	private int lockLeft = 0;
	private long targetShipId = 0L;
	private int savedFlash = 0;

	private Button kindBtn, vlsBtn, skimBtn, saveBtn;
	private EditBox heEdit, lockEdit, minEdit, maxEdit, cdEdit, salvoEdit;

	public AIMissileScreen(AIMissileMenu menu, Inventory inv, Component title) {
		super(menu, inv, title);
		this.imageWidth = 360;
		this.imageHeight = 240;
	}

	@Override
	protected void init() {
		super.init();
		int lx = this.leftPos + 16;
		int rx = this.leftPos + 190;
		int y0 = this.topPos + 28;

		kindBtn = Button.builder(Component.literal("弹种: " + AiMissileKind.byId(kindId).zhName()), btn -> {
			cycleKind();
			btn.setMessage(Component.literal("弹种: " + AiMissileKind.byId(kindId).zhName()));
			fillKindDefaults();
			refreshEdits();
		}).bounds(lx, y0, 160, 20).build();
		this.addRenderableWidget(kindBtn);

		this.addRenderableWidget(Button.builder(Component.literal("伤害HE"), b -> {}).bounds(lx, y0 + 26, 70, 18).build());
		heEdit = numBox(lx + 74, y0 + 26, 70, String.format("%.1f", hePower));
		this.addRenderableWidget(heEdit);

		this.addRenderableWidget(Button.builder(Component.literal("锁定(s)"), b -> {}).bounds(lx, y0 + 50, 70, 18).build());
		lockEdit = numBox(lx + 74, y0 + 50, 70, String.format("%.1f", lockTicks / 20.0f));
		this.addRenderableWidget(lockEdit);

		this.addRenderableWidget(Button.builder(Component.literal("齐射"), b -> {}).bounds(lx, y0 + 74, 70, 18).build());
		salvoEdit = numBox(lx + 74, y0 + 74, 40, String.valueOf(salvo));
		this.addRenderableWidget(salvoEdit);

		this.addRenderableWidget(Button.builder(Component.literal("冷却(s)"), b -> {}).bounds(lx, y0 + 98, 70, 18).build());
		cdEdit = numBox(lx + 74, y0 + 98, 70, String.valueOf(cooldownTicks / 20));
		this.addRenderableWidget(cdEdit);

		this.addRenderableWidget(Button.builder(Component.literal("最近(m)"), b -> {}).bounds(rx, y0, 70, 18).build());
		minEdit = numBox(rx + 74, y0, 70, String.valueOf((int) minRange));
		this.addRenderableWidget(minEdit);

		this.addRenderableWidget(Button.builder(Component.literal("最远(m)"), b -> {}).bounds(rx, y0 + 26, 70, 18).build());
		maxEdit = numBox(rx + 74, y0 + 26, 70, String.valueOf((int) maxRange));
		this.addRenderableWidget(maxEdit);

		vlsBtn = Button.builder(Component.literal("VLS: " + (vls ? "§a开" : "§c关")), btn -> {
			vls = !vls;
			btn.setMessage(Component.literal("VLS: " + (vls ? "§a开" : "§c关")));
		}).bounds(rx, y0 + 50, 90, 20).build();
		this.addRenderableWidget(vlsBtn);
		skimBtn = Button.builder(Component.literal("掠海: " + (seaSkimming ? "§a开" : "§c关")), btn -> {
			seaSkimming = !seaSkimming;
			btn.setMessage(Component.literal("掠海: " + (seaSkimming ? "§a开" : "§c关")));
		}).bounds(rx, y0 + 74, 90, 20).build();
		this.addRenderableWidget(skimBtn);

		saveBtn = Button.builder(Component.literal("§a保存"), btn -> {
			sendConfig();
			savedFlash = 40;
		}).bounds(lx, y0 + 130, 100, 22).build();
		this.addRenderableWidget(saveBtn);

		this.addRenderableWidget(Button.builder(Component.literal("§c测试发射"), btn ->
				RadarAddonNetwork.INSTANCE.sendToServer(new TestFirePacket(menu.getBlockPos()))
		).bounds(lx + 110, y0 + 130, 100, 22).build());

		RadarAddonNetwork.INSTANCE.sendToServer(new RequestSyncPacket(menu.getBlockPos()));
	}

	private EditBox numBox(int x, int y, int w, String value) {
		EditBox box = new EditBox(this.font, x, y, w, 18, Component.literal(""));
		box.setValue(value);
		box.setMaxLength(8);
		box.setFilter(s -> s.matches("[0-9.]*") || s.isEmpty());
		return box;
	}

	private void cycleKind() {
		kindId = (kindId + 1) % AiMissileKind.values().length;
	}

	private void fillKindDefaults() {
		AiMissileKind k = AiMissileKind.byId(kindId);
		hePower = k.defaultHe();
		vls = k.defaultVls();
		cooldownTicks = k.defaultCooldownTicks();
	}

	private void refreshEdits() {
		if (heEdit != null) heEdit.setValue(String.format("%.1f", hePower));
		if (lockEdit != null) lockEdit.setValue(String.format("%.1f", lockTicks / 20.0f));
		if (cdEdit != null) cdEdit.setValue(String.valueOf(cooldownTicks / 20));
		if (salvoEdit != null) salvoEdit.setValue(String.valueOf(salvo));
		if (minEdit != null) minEdit.setValue(String.valueOf((int) minRange));
		if (maxEdit != null) maxEdit.setValue(String.valueOf((int) maxRange));
		if (kindBtn != null) kindBtn.setMessage(Component.literal("弹种: " + AiMissileKind.byId(kindId).zhName()));
		if (vlsBtn != null) vlsBtn.setMessage(Component.literal("VLS: " + (vls ? "§a开" : "§c关")));
		if (skimBtn != null) skimBtn.setMessage(Component.literal("掠海: " + (seaSkimming ? "§a开" : "§c关")));
	}

	private void sendConfig() {
		try {
			float he = Float.parseFloat(heEdit.getValue());
			int lock = Math.max(5, (int) (Float.parseFloat(lockEdit.getValue()) * 20));
			int cd = Math.max(20, Integer.parseInt(cdEdit.getValue()) * 20);
			int sal = Math.max(1, Integer.parseInt(salvoEdit.getValue()));
			double min = Double.parseDouble(minEdit.getValue());
			double max = Double.parseDouble(maxEdit.getValue());
			hePower = he;
			lockTicks = lock;
			cooldownTicks = cd;
			salvo = sal;
			minRange = min;
			maxRange = max;
			RadarAddonNetwork.INSTANCE.sendToServer(new AiMissileConfigPacket(
					menu.getBlockPos(), kindId, hePower, lockTicks, minRange, maxRange, cooldownTicks, salvo, vls, seaSkimming));
		} catch (Exception ignored) {}
	}

	public void applySync(int kindId, float hePower, int lockTicks, double minRange, double maxRange,
						  int cooldownTicks, int salvo, boolean vls, boolean seaSkimming,
						  int status, int cooldownLeft, int lockLeft, long targetShipId) {
		this.kindId = kindId;
		this.hePower = hePower;
		this.lockTicks = lockTicks;
		this.minRange = minRange;
		this.maxRange = maxRange;
		this.cooldownTicks = cooldownTicks;
		this.salvo = salvo;
		this.vls = vls;
		this.seaSkimming = seaSkimming;
		this.status = status;
		this.cooldownLeft = cooldownLeft;
		this.lockLeft = lockLeft;
		this.targetShipId = targetShipId;
		refreshEdits();
	}

	public void setMode(int mode) {
		this.kindId = Math.max(0, Math.min(AiMissileKind.values().length - 1, mode));
		if (kindBtn != null) kindBtn.setMessage(Component.literal("弹种: " + AiMissileKind.byId(kindId).zhName()));
	}

	public void setDumbMode(boolean ignored) {}

	public void setStatus(int s, int cd) {
		this.status = s;
		this.cooldownLeft = cd;
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		this.renderBackground(g);
		g.fill(this.leftPos, this.topPos, this.leftPos + imageWidth, this.topPos + imageHeight, 0xDD111111);
		g.drawCenteredString(this.font, "AI导弹发射器", this.leftPos + imageWidth / 2, this.topPos + 8, 0xFF5555);
		super.render(g, mouseX, mouseY, partialTick);

		String st = switch (status) {
			case 2 -> "§c锁定 " + String.format("%.1f", lockLeft / 20.0f) + "s";
			case 3 -> "§6发射中";
			case 4 -> "§7冷却 " + String.format("%.0f", cooldownLeft / 20.0f) + "s";
			default -> "§a搜索中";
		};
		if (targetShipId != 0L) st += "  §8#" + targetShipId;
		g.drawString(this.font, st, this.leftPos + 16, this.topPos + 200, 0xFFFFFF);
		g.drawString(this.font, "§8锁定时目标船红柱呼吸；玩家 ESM 会 FC LOCK。弹吃诱饵。", this.leftPos + 16, this.topPos + 214, 0xAAAAAA);

		if (savedFlash > 0) {
			savedFlash--;
			g.drawCenteredString(this.font, "§a已保存", this.leftPos + imageWidth / 2, this.topPos + 176, 0x00FF00);
		}
	}

	@Override
	protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {}

	@Override
	protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {}
}

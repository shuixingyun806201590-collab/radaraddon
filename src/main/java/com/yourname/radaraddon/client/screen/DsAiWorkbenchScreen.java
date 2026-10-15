package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.deadlystrike.DsAssetChannel;
import com.yourname.radaraddon.deadlystrike.DsAssetCommandPacket;
import com.yourname.radaraddon.deadlystrike.DsAssetResultPacket;
import com.yourname.radaraddon.deadlystrike.DsAssetTransferPacket;
import com.yourname.radaraddon.deadlystrike.v2.DsAssetLimits;
import com.yourname.radaraddon.deadlystrike.v2.DsBlueprintService;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

/** Workshop for one draft. Buttons wait for the server result before they change the draft. */
@OnlyIn(Dist.CLIENT)
public class DsAiWorkbenchScreen extends Screen {

	private final BlockPos pos;
	private final long shipId;
	private final List<String> library = new ArrayList<>();
	private String status = "等待服务器确认方案。名称可改；旧图不自动转换。";
	private String pending = "";
	private String requestId = "";
	private EditBox nameBox;
	private int libraryAt;
	private long requestStarted;

	public DsAiWorkbenchScreen(BlockPos pos, long shipId) {
		super(Component.literal("AI工坊"));
		this.pos = pos == null ? BlockPos.ZERO : pos.immutable();
		this.shipId = shipId;
	}

	@Override
	protected void init() {
		int x = width / 2 - 170;
		int y = 40;
		nameBox = new EditBox(font, x, 18, 250, 16, Component.literal("名称"));
		nameBox.setMaxLength(80);
		nameBox.setValue("plan");
		addRenderableWidget(nameBox);
		addRenderableWidget(Button.builder(Component.literal("重新读取当前"), b -> send("OPEN")).bounds(x, y, 160, 20).build());
		addRenderableWidget(Button.builder(Component.literal("新建V2轰炸方案"), b -> send("NEW")).bounds(x, y + 22, 160, 20).build());
		addRenderableWidget(Button.builder(Component.literal("添加机炮"), b -> send("ADD")).bounds(x, y + 44, 160, 20).build());
		addRenderableWidget(Button.builder(Component.literal("迁移旧图"), b -> send("MIGRATE")).bounds(x, y + 66, 160, 20).build());
		addRenderableWidget(Button.builder(Component.literal("逻辑预演"), b -> send("PREVIEW")).bounds(x, y + 88, 160, 20).build());
		addRenderableWidget(Button.builder(Component.literal("保存方案"), b -> send("SAVE")).bounds(x + 180, y, 160, 20).build());
		addRenderableWidget(Button.builder(Component.literal("保存完整蓝图"), b -> send("FULL")).bounds(x + 180, y + 22, 160, 20).build());
		addRenderableWidget(Button.builder(Component.literal("应用到当前"), b -> send("APPLY")).bounds(x + 180, y + 44, 160, 20).build());
		addRenderableWidget(Button.builder(Component.literal("生成/报价"), b -> send("SPAWN")).bounds(x + 180, y + 66, 160, 20).build());
		addRenderableWidget(Button.builder(Component.literal("支付生成"), b -> send("PAY")).bounds(x + 180, y + 88, 160, 20).build());
		addRenderableWidget(Button.builder(Component.literal("库列表"), b -> send("LIST")).bounds(x, y + 112, 76, 20).build());
		addRenderableWidget(Button.builder(Component.literal("下一条"), b -> nextLibrary()).bounds(x + 84, y + 112, 76, 20).build());
		addRenderableWidget(Button.builder(Component.literal("读取所选"), b -> send("LOAD")).bounds(x + 180, y + 112, 76, 20).build());
		addRenderableWidget(Button.builder(Component.literal("导出"), b -> send("EXPORT")).bounds(x + 264, y + 112, 76, 20).build());
		addRenderableWidget(Button.builder(Component.literal("导入"), b -> upload()).bounds(x, y + 136, 76, 20).build());
		addRenderableWidget(Button.builder(Component.literal("撤销"), b -> send("UNDO")).bounds(x + 84, y + 136, 76, 20).build());
		addRenderableWidget(Button.builder(Component.literal("重做"), b -> send("REDO")).bounds(x + 168, y + 136, 76, 20).build());
		addRenderableWidget(Button.builder(Component.literal("返回"), b -> onClose()).bounds(x + 264, y + 136, 76, 20).build());
		addRenderableWidget(Button.builder(Component.literal("存成能力"), b -> send("SAVE_MOD")).bounds(x, y + 158, 160, 20).build());
		addRenderableWidget(Button.builder(Component.literal("装上能力"), b -> send("USE_MOD")).bounds(x + 180, y + 158, 160, 20).build());
	}

	private void nextLibrary() {
		if (library.isEmpty() || nameBox == null) {
			status = "先点库列表";
			return;
		}
		libraryAt = (libraryAt + 1) % library.size();
		nameBox.setValue(library.get(libraryAt));
		status = "已选 " + library.get(libraryAt);
	}

	public void library(String names) {
		library.clear();
		libraryAt = 0;
		if (names != null) {
			for (String line : names.split("\n", -1)) {
				if (!line.isBlank()) {
					library.add(line.trim());
				}
			}
		}
		if (nameBox != null && !library.isEmpty()) {
			nameBox.setValue(library.get(0));
		}
	}

	private void send(String op) {
		if (!pending.isEmpty()) {
			return;
		}
		pending = op;
		requestStarted = System.nanoTime();
		requestId = shipId + "-" + op + "-" + System.currentTimeMillis();
		if ("EXPORT".equals(op)) com.yourname.radaraddon.client.DsAssetInbox.expect(requestId);
		status = "等待服务器";
		String name = nameBox == null || nameBox.getValue().isBlank() ? "plan" : nameBox.getValue().trim();
		DsAssetChannel.sendToServer(new DsAssetCommandPacket(pos, shipId, op, name, requestId, true));
	}

	private void upload() {
		if (!pending.isEmpty()) {
			return;
		}
		Path dir = Minecraft.getInstance().gameDirectory.toPath().resolve("radaraddon-import");
		Path file;
		try (Stream<Path> files = Files.list(dir)) {
			file = files.filter(path -> path.getFileName().toString().endsWith(".dsai2")).findFirst().orElse(null);
		} catch (Exception ex) {
			status = "把 .dsai2 放进游戏目录的 radaraddon-import";
			return;
		}
		if (file == null) {
			status = "radaraddon-import 里没有 .dsai2";
			return;
		}
		try {
			byte[] body;
			try (var input = Files.newInputStream(file)) { body = input.readNBytes(DsAssetLimits.MAX_BYTES + 1); }
			if (body.length == 0 || body.length > DsAssetLimits.MAX_BYTES) {
				status = "导入文件为空或过大";
				return;
			}
			int size = DsAssetLimits.MAX_CHUNK;
			int count = (body.length + size - 1) / size;
			String hash = DsBlueprintService.sha(body);
			String id = "up" + System.currentTimeMillis();
			pending = "IMPORT";
			requestId = id;
			status = "正在上传";
			DsAssetChannel.sendToServer(new DsAssetTransferPacket(id, "BEGIN", 0, body.length, count, hash, new byte[0]));
			for (int i = 0; i < count; i++) {
				int from = i * size;
				byte[] part = Arrays.copyOfRange(body, from, Math.min(body.length, from + size));
				DsAssetChannel.sendToServer(new DsAssetTransferPacket(id, "CHUNK", i, body.length, count, hash, part));
			}
			DsAssetChannel.sendToServer(new DsAssetTransferPacket(id, "END", count, body.length, count, hash, new byte[0]));
		} catch (Exception ex) {
			pending = "";
			status = "读取导入文件失败";
		}
	}

	public void accept(DsAssetResultPacket pkt) {
		if (pkt == null || pkt.requestId == null || !pkt.requestId.equals(requestId)) {
			return;
		}
		if ("SENT".equals(pkt.code)) return;
		if ("IMPORT".equals(pending) && (pkt.note == null || !pkt.note.startsWith("END"))) {
			return;
		}
		if ("BLOCKS".equals(pending) && "OK".equals(pkt.code) && pkt.note != null
				&& (pkt.note.startsWith("BEGIN") || pkt.note.startsWith("CHUNK"))) {
			return;
		}
		pending = "";
		status = pkt.note == null || pkt.note.isBlank() ? pkt.code : pkt.note;
	}

	@Override
	public void tick() {
		super.tick();
		if ("EXPORT".equals(pending) && System.nanoTime() - requestStarted > 15_000_000_000L) {
			pending = "";
			status = "导出未完成，请重试；原文件保留";
		}
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		renderBackground(graphics);
		super.render(graphics, mouseX, mouseY, partialTick);
		graphics.drawCenteredString(font, "方案名称 / 库编号", width / 2, 6, 0xFFD27A);
		graphics.drawCenteredString(font, "事件  控制  判断  机动  武器  记忆", width / 2, 18, 0x6CB6FF);
		graphics.drawCenteredString(font, status, width / 2, height / 2 + 70, 0xFFFFFF);
	}

	public void downloaded(String request, String note) {
		if (!requestId.equals(request)) return;
		pending = "";
		status = note;
	}

	/** The workbench channel carries B1 text only, and never more than the codec allows. */
	public boolean submitBlocks(String text) {
		if (com.yourname.radaraddon.deadlystrike.v2.blocks.DsBlockEditor.packet(text) == null) {
			status = "积木文本过长或不是 B1";
			return false;
		}
		if (!pending.isEmpty()) return false;
		byte[] body = text.getBytes(StandardCharsets.UTF_8);
		if (body.length == 0 || body.length > DsAssetLimits.MAX_BYTES) {
			status = "积木文本过长或不是 B1";
			return false;
		}
		int size = DsAssetLimits.MAX_CHUNK;
		int count = (body.length + size - 1) / size;
		String hash = DsBlueprintService.sha(body);
		String id = "blk" + System.currentTimeMillis();
		pending = "BLOCKS";
		requestId = id;
		status = "正在交给服务器";
		DsAssetChannel.sendToServer(new DsAssetTransferPacket(id, "BEGIN", 0, body.length, count, hash, new byte[0]));
		for (int i = 0; i < count; i++) {
			int from = i * size;
			byte[] part = Arrays.copyOfRange(body, from, Math.min(body.length, from + size));
			DsAssetChannel.sendToServer(new DsAssetTransferPacket(id, "CHUNK", i, body.length, count, hash, part));
		}
		DsAssetChannel.sendToServer(new DsAssetTransferPacket(id, "END", count, body.length, count, hash, new byte[0]));
		return true;
	}
}

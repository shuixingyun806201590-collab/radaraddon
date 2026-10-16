package com.yourname.radaraddon.peek;

import com.yourname.radaraddon.network.PeekCamRequestPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 专用服把 JPEG 写到 {@code 服目录/peek/}，QQ 控服去取。
 */
public final class PeekCamOps {

	public static final int TIMEOUT_MS = 8000;
	public static final int COOLDOWN_MS = 6000;
	public static final int MIN_JPEG = 800;

	private static final AtomicInteger NEXT = new AtomicInteger(1);
	private static final Map<Integer, PeekCamJob> PENDING = new ConcurrentHashMap<>();
	private static final Map<UUID, Long> LAST_MS = new ConcurrentHashMap<>();

	private PeekCamOps() {}

	public static String request(MinecraftServer server, String rawName) {
		String name = rawName == null ? "" : rawName.trim();
		if (name.length() < 1 || name.length() > 32) {
			writeStatus(server, false, name, "游戏名不对");
			return "§c游戏名不对";
		}
		ServerPlayer target = resolve(server, name);
		if (target == null) {
			writeStatus(server, false, name, "找不到在线玩家 " + name);
			return "§c找不到在线玩家 " + name;
		}
		String shown = target.getGameProfile().getName();
		long now = System.currentTimeMillis();
		Long last = LAST_MS.get(target.getUUID());
		if (last != null && now - last < COOLDOWN_MS) {
			writeStatus(server, false, shown, "刚拍过 " + shown + "，等几秒再视奸");
			return "§c刚拍过，等几秒";
		}
		int token = NEXT.getAndIncrement();
		if (token <= 0) {
			NEXT.set(1);
			token = NEXT.getAndIncrement();
		}
		PENDING.put(token, new PeekCamJob(token, target.getUUID(), shown, now));
		LAST_MS.put(target.getUUID(), now);
		com.yourname.radaraddon.network.ExtNetwork.sendToClient(target, new PeekCamRequestPacket(token));
		return "§a正在拍 " + shown + " 的第三人称";
	}

	public static void accept(ServerPlayer sender, int token, byte[] jpeg) {
		if (sender == null) return;
		MinecraftServer server = sender.getServer();
		if (server == null) return;
		PeekCamJob job = PENDING.remove(token);
		if (job == null || !job.uuid.equals(sender.getUUID())) return;
		byte[] data = jpeg == null ? new byte[0] : jpeg;
		if (data.length < MIN_JPEG) {
			writeStatus(server, false, job.name, "截图失败（对方可能开着界面、没装同版模组，或这帧是黑的）");
			return;
		}
		File dir = peekDir(server);
		if (dir == null) {
			writeStatus(server, false, job.name, "服目录写不了 peek");
			return;
		}
		try {
			atomicWrite(new File(dir, "latest.jpg"), data);
			atomicWrite(new File(dir, sanitize(job.name) + ".jpg"), data);
			writeStatus(server, true, job.name, "");
		} catch (Exception e) {
			writeStatus(server, false, job.name, "写文件失败");
		}
	}

	public static void tick(MinecraftServer server) {
		if (server == null || PENDING.isEmpty()) return;
		long now = System.currentTimeMillis();
		List<Integer> dead = new ArrayList<>();
		for (PeekCamJob job : PENDING.values()) {
			if (now - job.startMs > TIMEOUT_MS) dead.add(job.token);
		}
		for (int token : dead) {
			PeekCamJob job = PENDING.remove(token);
			if (job == null) continue;
			writeStatus(server, false, job.name, "对方客户端没回图（没装同版 radaraddon、卡着，或协议还是旧的）");
		}
	}

	private static ServerPlayer resolve(MinecraftServer server, String q) {
		ServerPlayer exact = server.getPlayerList().getPlayerByName(q);
		if (exact != null) return exact;
		List<ServerPlayer> ignore = new ArrayList<>();
		List<ServerPlayer> prefix = new ArrayList<>();
		String low = q.toLowerCase();
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			String n = p.getGameProfile().getName();
			if (n.equalsIgnoreCase(q)) ignore.add(p);
			else if (n.toLowerCase().startsWith(low)) prefix.add(p);
		}
		if (ignore.size() == 1) return ignore.get(0);
		if (ignore.size() > 1) return null;
		if (prefix.size() == 1) return prefix.get(0);
		return null;
	}

	private static File peekDir(MinecraftServer server) {
		try {
			File dir = new File(server.getServerDirectory(), "peek");
			if (!dir.isDirectory() && !dir.mkdirs()) return null;
			return dir;
		} catch (Exception e) {
			return null;
		}
	}

	private static void writeStatus(MinecraftServer server, boolean ok, String name, String err) {
		File dir = peekDir(server);
		if (dir == null) return;
		String json = "{\"ok\":" + (ok ? "true" : "false")
				+ ",\"name\":\"" + escapeJson(name) + "\""
				+ ",\"err\":\"" + escapeJson(err) + "\""
				+ ",\"t\":" + System.currentTimeMillis() + "}";
		try {
			atomicWrite(new File(dir, "latest.json"), json.getBytes(StandardCharsets.UTF_8));
		} catch (Exception ignored) {
		}
	}

	private static void atomicWrite(File dest, byte[] bytes) throws Exception {
		File tmp = new File(dest.getParentFile(), dest.getName() + ".tmp");
		Files.write(tmp.toPath(), bytes);
		try {
			Files.move(tmp.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (Exception e) {
			Files.move(tmp.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING);
		}
	}

	private static String sanitize(String name) {
		if (name == null || name.isEmpty()) return "player";
		String s = name.replaceAll("[^A-Za-z0-9._-]", "_");
		return s.isEmpty() ? "player" : s;
	}

	private static String escapeJson(String s) {
		if (s == null) return "";
		return s.replace("\\", "\\\\").replace("\"", "\\\"");
	}
}

#!/usr/bin/env python3
"""RS-1 旋翼多人显示同步（用户 10-28："别人可以看螺旋桨是没有动的 没有任何地面扬尘 但是个别人看着是有扬尘 但是螺旋桨是不动的"）。

离线复现 + 源码契约（这里没有游戏）：
1. 投递模型：服务端旋翼转速比随时间变化；驾驶者是 VS 船区块观察者，旁观者客户端留着船坞区块（我们的
   untrack 守卫拦了 forget）但已被 VS 移出观察者。按源码里实际存在的下发路径算每个客户端看到的转速比。
   修前只有 Create sendData（只到区块追踪者）→ 旁观者恒为 0；修后 RS-1 包按世界距离下发 → 跟上。
2. 扬尘：修前服务端 sendParticles（32 格内的人才收到）+ 客户端按本地转速再出一份；修后只剩客户端一份。
3. 桨叶角：按渲染时游戏时间积分，不靠客户端 tick 累加。
4. 协议：独立通道 radaraddon:rotor 协议 1，主通道 371 / 包数不动。
可选：VS_JAR=<valkyrienskies-120-2.3.0-beta.10.jar> 用 javap 核对 VS 的 getPlayers / unwatch 字节码事实。
Run: python tools/ai/test_rotor_sync.py
"""
from pathlib import Path
import os
import re
import subprocess
import sys
import tempfile
import zipfile

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
BE = (J / "rotor/HeliRotorBlockEntity.java").read_text(encoding="utf-8")
HOOKS = (J / "client/HeliRotorClientHooks.java").read_text(encoding="utf-8")
MOD = (J / "RadarAddonMod.java").read_text(encoding="utf-8")
MAIN = (J / "network/RadarAddonNetwork.java").read_text(encoding="utf-8")


def opt(rel):
    p = J / rel
    return p.read_text(encoding="utf-8") if p.exists() else ""


SYNC = opt("rotor/RotorSpinSync.java")
NET = opt("network/RotorNetwork.java")
PKT = opt("network/RotorSpinSyncPacket.java")
fails = 0


def check(ok, what):
    global fails
    print(("PASS " if ok else "FAIL ") + what)
    fails += 0 if ok else 1


def const(src, name, default=None):
    m = re.search(r"\b" + name + r"\s*=\s*([0-9.]+)", src)
    return float(m.group(1)) if m else default


# ---------------------------------------------------------------- 1. delivery model
HAS_RS1 = "spinSync.tick(sl, worldPosition, spinRatio())" in BE and "class RotorSpinSync" in SYNC
RANGE = const(SYNC, "RANGE", 0.0)
MIN_GAP = int(const(SYNC, "MIN_GAP", 1))
SCAN_EVERY = int(const(SYNC, "SCAN_EVERY", 1))
STEP = int(const(SYNC, "STEP", 1))
BE_SYNC_EVERY = 13  # syncCooldown = 12 → sendData every 13 ticks


def to_milli(s):
    return max(0, min(1250, round(s * 1000)))


def worth(sent, now):  # RotorSpinSync.worthSending
    if sent < 0:
        return True
    if now == sent:
        return False
    if now == 0 or sent == 0:
        return True
    return abs(now - sent) >= STEP


def server_spin(t):
    if t < 40:
        return 0.0
    if t < 120:
        return min(1.0, (t - 40) / 60)  # Create speed ramps as the engine spins up
    if t < 400:
        return 1.0
    if t < 430:
        return 0.5
    return 0.0


def simulate():
    """Per tick: what spin ratio each client renders. Returns (driver, bystander, newcomer) traces + packet count."""
    # players: (name, world distance per tick, VS chunk watcher?)
    players = {
        "driver": (lambda t: 0.0, True),
        "bystander": (lambda t: 20.0, False),          # 20 m away, chunk kept stale by our guard
        "newcomer": (lambda t: 600.0 if t < 200 else 30.0, False),  # walks up at t=200, never re-watched
    }
    seen = {n: 0.0 for n in players}   # client-side spin (Create speed snapshot = 0 at parking)
    synced = {n: None for n in players}
    trace = {n: [] for n in players}
    sent_milli, sent_at, scan, told, packets = -1, -10**9, 0, set(), 0
    for t in range(600):
        s = server_spin(t)
        # Create sendData → ChunkMap.getPlayers(shipyard chunk) = VS watchers only
        if t % BE_SYNC_EVERY == 0:
            for n, (_, watcher) in players.items():
                if watcher:
                    seen[n] = s
        if HAS_RS1:
            milli = to_milli(s)
            changed = worth(sent_milli, milli) and t - sent_at >= MIN_GAP
            scan += 1
            if changed or scan >= SCAN_EVERY:
                scan = 0
                if changed:
                    sent_milli, sent_at = milli, t
                    told = set()
                in_range = set()
                for n, (dist, _) in players.items():
                    if dist(t) > RANGE:
                        continue
                    in_range.add(n)
                    if n not in told:
                        synced[n] = sent_milli / 1000
                        packets += 1
                told = in_range
        for n in players:
            trace[n].append(synced[n] if synced[n] is not None else seen[n])
    return trace, packets


trace, packets = simulate()
server = [server_spin(t) for t in range(600)]


def lag_ok(name, start, tol, max_lag):
    """Client follows the server within tol, allowing max_lag ticks of delay."""
    for t in range(start, 600):
        window = [server[k] for k in range(max(0, t - max_lag), t + 1)]
        if not any(abs(trace[name][t] - w) <= tol for w in window):
            return False, t
    return True, None


ok, t_bad = lag_ok("driver", 0, 0.031, BE_SYNC_EVERY)
check(ok, "driver (VS watcher) follows the server spin")
ok, t_bad = lag_ok("bystander", 0, STEP / 1000 + 0.001, max(MIN_GAP, 1))
check(ok, f"bystander 20 m away, chunk kept but not watched, sees the rotor spin (first wrong tick: {t_bad})")
ok, t_bad = lag_ok("newcomer", 200 + SCAN_EVERY, STEP / 1000 + 0.001, max(MIN_GAP, 1))
check(ok, f"player who walks up later gets the current spin within {SCAN_EVERY} ticks (first wrong tick: {t_bad})")
check(max(trace["bystander"][150:390]) > 0.9, "bystander blades turn at full rate while the server rotor is at full RPM")
check(packets <= 600 / max(MIN_GAP, 1) * 3 / 4, f"bandwidth: {packets} spin packets for 3 players over 600 ticks (change-driven)")

# ---------------------------------------------------------------- 2. rotor packet / helper source contracts
check(RANGE >= 128 and RANGE <= 196, "range covers VS ship load distance 128 and stays inside unload 196")
check("VsShipCache.getBlockWorldPos(level, pos)" in SYNC and "p.distanceToSqr(world.x, world.y, world.z)" in SYNC,
      "recipients chosen by the rotor's world position, not shipyard chunk tracking")
check("level.players()" in SYNC and "getChunk" not in SYNC, "same-level players only; never loads a chunk")
check("public final class RotorSpinSync" in SYNC and "public final class RotorSpinSyncPacket" in PKT,
      "top-level helper / packet classes (tick + network path)")
check("if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;" in BE.split("private void tickServer()")[1][:200]
      if "private void tickServer()" in BE else False, "server sync only runs on live levels (FakeLevel guard)")
check("syncedSpin >= 0f && level != null && level.isClientSide" in BE, "client spin ratio prefers the server's RS-1 value")
check("public static void applySpin(RotorSpinSyncPacket pkt)" in HOOKS and "level.hasChunkAt(pkt.pos)" in HOOKS,
      "client handler: drops packets for chunks it does not have, never loads")
check('"com.yourname.radaraddon.client.HeliRotorClientHooks", "applySpin"' in PKT and "SafeClientDispatch.run(" in PKT,
      "packet reaches client code by reflection (dedicated server never links client classes)")

# ---------------------------------------------------------------- 3. dust: one client-side source
check("sendParticles" not in BE and "spawnDust(" not in BE, "server no longer broadcasts rotor dust (32-block packet flood, second source)")
check("ModParticles.ROTOR_DUST" in HOOKS and "Mth.clamp((int) (16 + strength * 36), 14, 52)" in HOOKS,
      "client dust keeps the old server density")
check("isLiveMinecraftLevel(level)) return;" in HOOKS.split("public static void onTick(")[1][:400]
      if "public static void onTick(" in HOOKS else False, "client dust / sound only on the live client level")

# ---------------------------------------------------------------- 4. blade angle by render time
ba = BE.split("public float bladeAngleRad(float partialTick) {")[1].split("\n    }\n")[0] if "bladeAngleRad" in BE else ""
check("level.getGameTime() + partialTick" in ba, "client blade angle integrates game time at render")
client_tick = BE.split("if (level.isClientSide) {")[1].split("return;")[0] if "if (level.isClientSide) {" in BE else ""
check("bladeAngle +=" not in client_tick, "client tick no longer the only thing that turns the blades")


def blade(frames, spin):  # port of the client branch
    angle, last = 0.0, -1.0
    out = []
    for now in frames:
        dt = 0.0 if last < 0 else now - last
        if dt < 0 or dt > 20:
            dt = 0.0
        last = now
        angle += spin * 0.95 * dt
        out.append(angle)
    return out


fr = [i * 0.37 for i in range(200)]  # ~54 fps, no BE tick involved
a = blade(fr, 1.0)
check(abs(a[-1] - 0.95 * fr[-1]) < 1e-6 and all(a[i] <= a[i + 1] for i in range(len(a) - 1)),
      "blades advance 0.95 rad/tick smoothly with frames only")

# ---------------------------------------------------------------- 5. protocol
check('new ResourceLocation("radaraddon", "rotor")' in NET and 'PROTOCOL = "1"' in NET
      and "NetworkDirection.PLAY_TO_CLIENT" in NET, "own channel radaraddon:rotor protocol 1, S2C only")
check("com.yourname.radaraddon.network.RotorNetwork.register();" in MOD, "channel registered at common setup")
check('PROTOCOL_VERSION = "390"' in MAIN and MAIN.count("registerMessage(") == 251 and "Rotor" not in MAIN.replace("HeliRotorAdjust", ""),
      "main channel unchanged: protocol 390, 251 registerMessage calls")
tick = BE.split("public void tick() {", 1)[1].split("private void tickServer()", 1)[0]
check("Class.forName" not in tick and ".getMethod(" not in tick
      and tick.index("if (level.isClientSide)") < tick.index("resolveClientTick()") < tick.index("hook.invokeExact(")
      and "MethodHandles.empty(signature)" in BE, "client-only lazy hook with cached lookup failure")
check("buf.writeBlockPos(pkt.pos);" in PKT and "buf.writeVarInt(pkt.spinMilli);" in PKT
      and "buf.readBlockPos(), buf.readVarInt()" in PKT, "encode / decode symmetric")

# ---------------------------------------------------------------- 6. optional: VS bytecode facts
vs = os.environ.get("VS_JAR")
if vs:
    with tempfile.TemporaryDirectory() as d:
        with zipfile.ZipFile(vs) as z:
            for n in ("org/valkyrienskies/mod/common/world/ChunkManagement.class",
                      "org/valkyrienskies/mod/mixin/server/world/MixinChunkMap.class"):
                z.extract(n, d)

        def jp(c):
            return subprocess.run(["javap", "-p", "-c", "-cp", d, c], capture_output=True, text=True).stdout
        cm = jp("org.valkyrienskies.mod.common.world.ChunkManagement")
        mc = jp("org.valkyrienskies.mod.mixin.server.world.MixinChunkMap")
        i_unt = cm.find("ServerPlayer.m_9088_")
        i_exec = cm.find("setExecutedChunkWatchTasks")
        check(0 <= i_unt < i_exec, "VS: unwatch calls untrackChunk, then records the unwatch as executed regardless")
        check("getIPlayersWatchingShipChunk" in mc and "postGetPlayersWatchingChunk" in mc,
              "VS: ChunkMap.getPlayers for a ship chunk = vanilla + VS watchers")

print(f"\n{'OK' if not fails else 'FAILED'}: {fails} failure(s)")
sys.exit(1 if fails else 0)

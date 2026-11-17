#!/usr/bin/env python3
"""PA-2 card (review 8.1 H2 / M4): what happens to a paratrooper hooked at the door and put just outside it.
Vanilla living entity in the air: y velocity v <- (v - 0.08) * 0.98 after each move; horizontal x 0.91 a tick.
PC-7 timing: CREW puts him outside at tick T END with zero velocity; PC-7's onLevelTick gives exitVelocity (own + plane
speed / 20) at T+1 END; the line arms on the 9th tick (parachute session's test_pa2_hook_at_door.py); after arming the pack
opens at FREEFALL 50 below the arming point or when the ground is within safeHeight(v) = 12 + 10 v (StaticLineMath).
    python tools/ai/para/pa2_exit_numbers.py > tools/ai/para/pa2_exit_numbers.txt
"""
ARM = 9


def run(plane_ms, ticks=40):
    s = plane_ms / 20.0
    y = vy = 0.0
    x = vx = 0.0
    plane = 0.0
    rows = []
    for t in range(1, ticks + 1):
        y += vy
        vy = (vy - 0.08) * 0.98
        x += vx
        vx *= 0.91
        if t == 1:
            vx = s                      # PC-7 leaveAircraft at T+1 END (CREW set it to zero at T)
        plane += s
        rows.append((t, -y, -vy, plane - x))
    return rows


print("tick  sink(blocks)  fall(b/t)  lag behind the door at 20 / 40 / 60 m/s")
r20, r40, r60 = run(20), run(40), run(60)
for i in range(16):
    t, sink, fall, lag20 = r20[i]
    print(f"{t:4d}  {sink:11.2f}  {fall:9.3f}  {lag20:6.1f} / {r40[i][3]:5.1f} / {r60[i][3]:5.1f}")
t, sink9, fall9, _ = r20[ARM - 1]
safe = 12 + 10 * fall9
need = 8 + 9 * fall9
print(f"\narming tick {ARM}: sunk {sink9:.2f}, falling {fall9:.3f} b/t; safeHeight {safe:.1f} (canopy needs about {need:.1f})")
print(f"lowest sill height that still opens in time: {sink9 + safe:.1f}; with 15 blocks for terrain rising outside the zone: "
      f"{sink9 + safe + 15:.1f} -> MIN_ALT 40")
print("tail clearance: the sweep behind the door has to cover the whole hull aft of the door, 0-6 below the sill (he is "
      "still within 6 below the sill until tick %d)" % next(t for t, s_, f_, l_ in r20 if s_ > 6))

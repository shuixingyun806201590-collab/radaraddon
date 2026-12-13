# RPG / APS feedback regression

`check.py` compiles the complete production `BreadCombatEffects`, `BreadRpgTerminal`, HEAT/HE terminal procedures and unchanged `BreadRpgRules`. It also extracts the exact current `BreadApsEngage.kill` and `playWorld` methods without altering their bodies.

Run with Java 17 and the original integration commit available locally:

```bash
python tools/ai/rpg_aps_feedback_20261213/effects/check.py --jdk /path/to/jdk17
```

The test boundaries in `facades.py` deliberately replace the Minecraft server, players/connections, block-damage service, ship transform service and registries. This is behavior evidence, not a running game or full Forge build. Independent validation separately compiles the packet sender against the actual Minecraft 1.20.1 API and round-trips actual vanilla particle/sound packets.

Covered behaviors:

- World viewers at 31 m, 600 m and the 768 m boundary receive a bounded vanilla particle packet; outside, invalid and other-dimension viewers do not. A seated viewer whose raw position is in the shipyard receives based on the resolved world position.
- The packet uses the client distance override; visual counts remain 24 fire/smoke + 20 sparks for RPG and 12 + 10 for APS, with one additional brief vanilla flash. This is packet delivery coverage, not a guarantee that terrain, fog or the particle budget render everything at 768 m.
- Sound identity, volume, pitch, native audible range and sub-block source coordinates are preserved. Seated viewers use world coordinates. Fixed-range sounds retain their fixed range.
- The viewer list can include TAOV/Forge fake players. Fake players and viewers with no listener, transport, channel or active connection are skipped before world-position resolution or packet delivery; real seated viewers still receive both effects. This follows the already established `weather/server/RegionalWeatherServer.canReceive` contract and `工作经验/lessons/weather-fake-player-channel.md`.
- Ordinary HEAT/HE impacts keep one native damage call and the original 20/35 living damage. Storage-space contacts use the already converted world impact point once.
- ERA absorbs the damaging terminal and consumes one panel while showing/hearing the impact. Repeated terminal calls do not consume another panel or emit another burst.
- Own-hull cancellation and missing transforms remain silent. Air timeout still uses a no-block terminal.
- APS intercept ends the projectile once, removes missile/chase bookkeeping once and retains three harmless fragments. It never calls the intercepted RPG's damaging terminal.

The exact old source fails three separate counterexamples: ordinary 64 m impact delivery, ERA feedback, and duplicate APS kill feedback. Old terminal/APS bytes are verified against their Git blobs before execution. Removing only the sender's `canReceive` guard also reproduces the null-listener failure for a fake-player audience. `evidence/result.json` lists actual source hashes and the distinction between complete classes and extracted methods.

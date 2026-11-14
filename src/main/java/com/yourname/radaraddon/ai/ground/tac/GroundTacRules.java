package com.yourname.radaraddon.ai.ground.tac;

/**
 * GV-4 constants of the sense and tactical layers (one instance per vehicle type; public fields so the bench can mutate one rule).
 * Distances in metres, times in ticks (20 / s), angles in radians. Defaults are the T-72 of GV-3: +14° elevation = about 390 m on the
 * flat (PL-007 §6 GV-3 registration: "≤ 380 m 或抢高地"), gun 2.0 m over the ground; "hull-down" = the running gear and lower hull (1.2 m,
 * what AP rounds break tracks with, TR-4) behind a crest the gun sees over. Top-level class.
 */
public final class GroundTacRules {
	// ---- sense ----
	/** Detection range for persons on foot / hulls; aircraft kept only under {@code heliMaxAgl} above the ground. */
	public double footRange = 700.0, hullRange = 900.0, heliRange = 700.0, heliMaxAgl = 60.0;
	/** Sense period (ticks; 4 = 5 Hz), line-of-sight hold (a fix older than this is not "visible"), track memory (drop after). */
	public int sensePeriod = 4, losHold = 12, memoryTtl = 600, maxLead = 100;
	/** GV-13: a track with no fix for this long whose last spot our own line of sight sees clear is dropped (destroyed / gone). */
	public int vanishTicks = 20;
	/** GV-18: a still target last fixed within this many ticks after our round (its flight) and gone counts as destroyed, line clear or not. */
	public int shotKillTicks = 60;
	/** GV-14 (vision): only a track that was slower than this (m/s) at its last fix can vanish in plain sight. */
	public double vanishSpeed = 2.0;
	/** Targets slower than this count as still (flank rule) after {@code stillTicks}. */
	public double stillSpeed = 1.0;
	public int stillTicks = 100;
	public int maxTracks = 8;
	/** Eye of the sense rays over the ground under the hull (over the turret roof: a ray from inside the hull hits the hull). */
	public double eyeHeight = 3.0;
	// ---- engagement geometry ----
	/** Gun (muzzle) height and lower-hull / running-gear top over the ground (hull-down test), gun clearance and cover margins, and the preferred range band. */
	public double gunHeight = 2.0, hullHeight = 1.2, gunClearance = 0.3, coverMargin = 0.1;
	/** The target's eye over its box centre for the cover test (a person's eye is 1.6 m up, box centre 0.9). */
	public double targetEye = 0.7;
	public double rangeMax = 380.0, rangePrefer = 300.0, rangeMin = 60.0;
	/**
	 * GV-12: the fire permission's own minimum range (m). {@code rangeMin} is where firing positions are chosen in the open; a target that
	 * turns up closer (a street corner, user 11-03 "巷战") is still shot at — the gunnery refuses a lay its depression cannot reach by itself.
	 */
	public double fireMin = 8.0;   // GV-18 trained (AI vs AI): 15 m left two hulls 11 m apart driving side by side for 28 s, neither firing
	// ---- GV-12 approach to engage (urban: user 11-03 "不肯主动出击，喜欢爬窝") ----
	/**
	 * When no spot round the hull has a gun line to the target, look round the TARGET: {@code approachRays} rays out of it, each followed
	 * while the ground stays within {@code approachWall} m of the target's ground (a street corridor between houses), candidates on the
	 * clear part at {@code approachRadii} (and at {@code closeRadii}, under {@code rangeMin}, costing {@code closeCost}), within
	 * {@code approachRise} m of the hull's or the target's ground (keeps roofs out), scored by travel ({@code approachTravelCost} per m) and
	 * range; at most {@code approachChecks} candidates get the exact gun-line test per search. Bench tac_urban (11-03, before): parked 80 m
	 * from the hull behind the houses for 120 s, no shot.
	 */
	public int approachRays = 64, approachChecks = 40;
	/** The way to an approach spot is re-searched after this many ticks without getting 5 m closer (GV-13). */
	public int approachStall = 300;
	/** GV-14: a close approach spot (under rangeMin) is looked at again every 2 searchRetry for this many ticks after it was chosen. */
	public int approachRetryFor = 400;
	public double approachWall = 1.5, approachRise = 6.0, approachTravelCost = 0.02, closeCost = 1.0;
	public double[] approachRadii = {64.0, 90.0, 120.0, 160.0, 210.0, 270.0, 330.0}, closeRadii = {25.0, 40.0};
	/** A firing position the nav could not reach is left out of the searches for {@code unreachTtl} ticks within {@code unreachRadius} m. */
	public int unreachTtl = 1200;
	public double unreachRadius = 10.0;
	/**
	 * GV-7: the hull counts as on its firing position within this radius (m); candidates keep {@code rangeMin} plus this from the target, so
	 * a hull that stops anywhere on the spot is still outside the minimum range (a spot on the 60 m ring parked the hull at 58 m: no shot).
	 */
	public double atPosRadius = 4.0;
	/** Frontal armour toward the threat: re-face when the bearing error exceeds this. */
	public double faceArc = Math.toRadians(30.0), faceHyst = Math.toRadians(12.0);
	// ---- shoot and scoot ----
	public int scootShots = 3;
	public double scootMin = 25.0, scootMax = 70.0;
	/** GV-18: farthest approach spot (straight line, m) a scoot takes when no spot on the scoot rings has a gun line; further = close in. */
	public double scootApproachMax = 80.0;
	/** GV-20: a scoot's firing-position search prefers no longer a range than the current one (aside, not back). */
	public boolean scootKeepRange = true;
	/**
	 * GV-20: a hull hurt under {@code breakHp} (above {@code reengageHp}) that has hidden this long (ticks) for want of a hull-down spot fights
	 * from any spot again — unless outgunned (two T-72s at 25 % in a town: no hull-down spot anywhere, one hid 40 s, bench mir_urban_s3).
	 * 0 = hide for good.
	 */
	public int hurtHideMax = 140;
	/** Firing-position search: ring radii and bearings, travel penalty per metre, hull-down bonus, elevation bonus per metre. */
	public double[] searchRadii = {0.0, 12.0, 25.0, 40.0, 60.0, 85.0};
	public int searchBearings = 12;
	public double travelCost = 0.012, hullDownBonus = 1.5, elevationBonus = 0.02, rangeCost = 0.006, mateSpacing = 14.0, mateCost = 1.0, laneCost = 1.2;
	/** Hull-down crest: a cover sample this far in front of the hull toward the target, at least {@code hullCoverMin} m away. */
	public double hullCoverMin = 4.0, hullCoverMax = 45.0;
	// ---- GV-17 fight on the move ----
	/**
	 * GV-17 (user 11-04 "T72就是感觉不喜欢移动 … 移动攻击能力还需要专门训练强化"): a hull with {@code hp ≥ moveFireHp}, the target in sight
	 * and reach and a clear gun line does not stand on its firing spot: after {@code moveShots} shots there (or {@code moveDwell} ticks) it
	 * takes the next spot {@code moveAngle} round the target, the other side each time (a weave at about the same range), and drives there
	 * at {@code moveFireSpeed} while the stabilised gun keeps firing; out of sight it moves at the usual speed. Hurt, immobile or blind it
	 * fights from hull-down spots as before. Only against an armed hull (vehicle / ship) at {@code moveFireMinRange} or more: persons cannot
	 * hurt the tank (standing fire hits them better), and the close street fights keep the corner tactics of GV-12 / GV-14 (weaving round a
	 * target 70 m away took the hull into its street). Values from tools/ai/tac_train.py over 54 GV-13 duels (task card GV-17).
	 */
	public boolean moveFire = true;
	public double moveFireSpeed = 4.0, moveAngle = Math.toRadians(25.0), moveFireHp = 0.6, moveFireMinRange = 100.0;
	public int moveShots = 1, moveDwell = 60;
	/**
	 * GV-17: legs are chained — within {@code moveChain} m of the spot, the shots of the leg fired (or the dwell over), the next leg is
	 * taken at once: no stop on the spot to pivot the nose back to the threat with the side shown (bench tac_angle: mean 54° on arrival).
	 * Hurt under {@code weaveHp} (= {@link #peekHp}) the hull stops weaving and goes back to the GV-13 / GV-14 reload cover; it still fires
	 * on the drive to its spots down to {@code moveFireHp} (round 5: a hard-ridge duel is won after the first hit only that way).
	 */
	public double moveChain = 8.0;
	/** GV-17: weave legs only at this hp or more ({@link #peekHp}): a hurt hull stands on its spot and backs into reload cover. */
	public double weaveHp = 0.7;
	/** GV-17: no weave leg while a platoon mate is within this many metres. */
	public double moveMateClear = 20.0;
	/**
	 * GV-17: longest weave leg (m): the angle round the target shrinks so the chord stays under it (25° round a target 260 m away is a
	 * 113 m leg, 28 s in the open at 4 m/s: bench tac_smoke_repair lost a track half way and repaired in the open).
	 */
	public double moveLegMax = 1000.0;
	/**
	 * GV-17: the drive to an ordinary firing / flank spot (not a scoot) with the target in the sights is capped at moveFireSpeed too, so
	 * the gun fires on the way (bench hard ridge: at engageSpeed × 1.5 the hull bucked over the crest, no shot, and lost 3 of 9 duels).
	 */
	public boolean moveFireToSpot = true;
	// ---- flank ----
	public double flankBearing = Math.toRadians(70.0), flankRange = 250.0;
	// ---- lost target / search ----
	/** Not seen for this long → go to the last known position; give up the search after {@code searchTimeout} ticks there. */
	public int lostAfter = 60, searchTimeout = 400;   // GV-18 trained: 8 s "目标暂失" waits in each lull
	/**
	 * GV-18: the line of sight to where the target should be has been clear this long, no fix of it for as long, and it is not seen: it is
	 * not there — search now (a heard / reported spot otherwise holds the hull for cueLost). Integer.MAX_VALUE = off.
	 */
	public int emptyLook = 100;
	// ---- patrol / march ----
	public double patrolRadius = 90.0, patrolReach = 12.0, marchStep = 80.0, marchReach = 25.0;
	public double patrolSpeed = 6.0, marchSpeed = 10.0, engageSpeed = 8.0;
	/** Friendly fire: no shot when a mate is within this of the line to the target, or within {@code mateTargetGap} of the target. */
	public double fratricideLane = 7.0, mateTargetGap = 12.0;
	/** Replan the firing position at most this often while nothing changed (ticks); retry a failed search after {@code searchRetry}. */
	public int firePosRefresh = 80, searchRetry = 40;
	/** Re-issue goTo when the wanted goal moved this far from the one driving (m). */
	public double goalRetarget = 6.0;
	// ---- GV-11 crew: smoke, repair, break contact, threat-aware routing ----
	/**
	 * Smoke salvos aboard (T-72B: eight 902A "Tucha" launchers in two banks; counted as three salvos), the cooldown between salvos (a
	 * withdrawal does not wait for it), and how many are kept back for a repair / withdrawal (a healthy hull hit in the open only smokes
	 * while it has more than this: with the mod's 16 s clouds a withdrawal over a crest needs two).
	 */
	public int smokeCharges = 3, smokeCooldown = 200, smokeReserve = 2;
	/** A withdrawal not yet in cover throws again this many ticks before its screen dies (bench 11-02: 16 s clouds died on the crest). */
	public int smokeRenew = 40;
	/**
	 * Aggression against smoke: fire at a target that went into smoke at most {@code smokeFireAge} ticks ago when it moved slower than
	 * {@code smokeFireSpeed} (m/s) — rounds fly through smoke; leave a firing spot whose gun line the smoke cuts after {@code smokeRepos}
	 * ticks for one at least {@code smokeSidestep} m away (out of the screen's shadow).
	 */
	public int smokeFireAge = 340, smokeRepos = 20;
	public double smokeFireSpeed = 3.0, smokeSidestep = 18.0;
	// ---- GV-11 armour use ----
	/**
	 * Angled stance against an armed hull (vehicle / ship): the nose {@code angleOffset} off the threat bearing (effective armour ×1/cos,
	 * CBC rounds glance off more), re-faced when off by {@code angleTol}; the turret keeps the gun on the target.
	 */
	public double angleOffset = Math.toRadians(30.0), angleTol = Math.toRadians(10.0);
	/**
	 * Back out (front to the threat) to a break / scoot spot within {@code reverseMax} m inside ±{@code reverseCone} of the tail, at
	 * {@code reverseSpeed} m/s, when the straight line back is drivable; cover spots reachable that way cost {@code reverseBonus} less.
	 * Short only: the T-72 reverses at about 4 km/h and the driver first swings the tail onto the spot (bench 11-02: 20 m backing
	 * over a crest stalled under fire) — the move is off a hull-down crest into turret-down, a longer way is driven under smoke.
	 */
	public double reverseMax = 16.0, reverseCone = Math.toRadians(60.0), reverseSpeed = 2.5, reverseBonus = 12.0;
	/** Backing that has not got 0.5 m closer for this many ticks is given up for driving (a step it cannot climb backwards). */
	public int backStall = 60;
	/**
	 * GV-13 reload cover ("turret-down between shots", user 11-03 "提升 ai 聪明程度"): after a round at an armed hull, while the gun
	 * reloads ({@code reloadTicks}: the T-72's 7.5 s), back {@code peekRadii} m into a spot where the threat's eye does not see the turret
	 * roof ({@code coverHeight}, terrain only) and drive back onto the firing spot {@code peekReturn} ticks before the gun is loaded;
	 * only when at least {@code peekMin} ticks of the reload would be spent hidden.
	 */
	public int reloadTicks = 150, peekReturn = 50, peekMin = 30;
	public double[] peekRadii = {4.0, 6.0, 8.0, 10.0, 12.0};
	/**
	 * Screen geometry = the mod's smoke grenade (SmokelauncherammogoEntity → cloud → OpticalSmokeVolume: radius 8, centre 2 m over the
	 * cloud, 320 ticks): clouds per salvo (GV-12 bench 11-03: four 8 m apart leave the centre line open until the clouds pass 4 m,
	 * 15 ticks; five 7 m apart make a 44 m wall that hides the tank's own gun line past the 18 m sidestep — tac_angle side-on 94°,
	 * tac_smoke_repair hit twice while repairing; three stay), distance toward the threat, spacing across, radius, the air burst over the ground
	 * ({@code smokeBurst}; GroundSmokeWorld fuses the grenade to burst there), the sphere centre over the ground (the cloud entity stands
	 * on the block the burst is in, floor(ground + 1.5) = ground + 1 on flat ground, and the sphere is 2 m over it), flight time, life.
	 */
	public int smokePuffs = 3, smokeLife = 320, smokeDelay = 20;
	public double smokeDist = 25.0, smokeSpacing = 9.0, smokeRadius = 8.0, smokeBurst = 1.5, smokeLift = 3.0;
	/** "Under fire": a hit within this many ticks. */
	public int underFireTicks = 100;
	/** Track repair: work ticks (15 s), and the quiet needed since the last hit for the work to go on (a hit stops the crew). */
	public int repairTicks = 300, repairQuiet = 100;
	/** Track repairs the crew can make per sortie (spare links / pins aboard). */
	public int repairKits = 2;
	/** Break contact below this health when under fire: cover spot candidates on these rings away from the threat; done after holding cover {@code breakHold} ticks unhit. */
	public double breakHp = 0.45, breakSpeed = 12.0;
	/** Under {@code breakHp} the hull fights again only from a hull-down spot; under this it stays in cover (gun on the threat). */
	public double reengageHp = 0.2;   // GV-18 trained: 0.3 = a T-72 at 25 % (4 rounds kill) hid for good — the AI-vs-AI standoff
	/**
	 * GV-18: the same thresholds in a proven even exchange (the target's last two shots at least {@code outgunTicks} apart and no two hits
	 * within that in the last {@code outgunMemory} ticks) — NaN = breakHp / reengageHp. Outgunned or not known yet keeps the GV-11 values
	 * (bench tac_reverse / tac_break_dry: a gun that fires every 2–3 s, the first hit already under breakHp).
	 */
	public double breakHpEven = Double.NaN, reengageHpEven = Double.NaN;
	public int outgunTicks = 140, outgunMemory = 600;
	public double[] breakRadii = {10.0, 15.0, 20.0, 35.0, 50.0, 70.0};
	public int breakBearings = 12, breakHold = 100, breakTimeout = 900;   // GV-18 trained: breakHold 200 → 100
	/**
	 * Height of the turret roof (T-72 blueprint: 2.69 m hull + 0.5 m clearance) the threat must not see from its eye — turret-down, not
	 * hull-down (bench 11-02: with 2.6 m the turret stayed in view "in cover") — and the bearing distance for a hit from an unseen gun.
	 */
	public double coverHeight = 3.2, unseenThreatRange = 200.0;
	/**
	 * Threat-aware routing (nav map penalty discs, shared by the zone's tanks): round a known enemy hull ({@code threatRadius}, keeps routes
	 * from running past it inside its minimum-range zone) and round the spot a hit was taken ({@code killZoneRadius}: the exposed spot is not
	 * driven through again soon), cost per metre at the centre and life.
	 */
	public double threatRadius = 70.0, threatCost = 2.0, killZoneRadius = 14.0, killZoneCost = 4.0;
	public int threatTtl = 400, killZoneTtl = 1200;
	// ---- GV-14 vision (user 11-03: "不要做提示，只需要给他做视觉系统，难度只做最高") ----
	/**
	 * Off = the GV-4 candidate feed (every candidate in range is a fix, line of sight only gates the gun). On: a candidate becomes a track
	 * only when the crew SEES it — inside a view cone, line of sight clear (terrain, blocks, smoke), and awareness built up — or HEARS it
	 * (a shot, an engine, a runner close by, a report); a heard fix is approximate and never fires the gun.
	 */
	public boolean vision = true;
	/**
	 * View cones (half angles) and their spotting gains: the gunner's sight along the turret (T-72 TPD-K1, 8×, narrow), the commander's
	 * look (scans its own sector), the driver's episcope along the hull. A target within {@code nearAware} m is noticed all round.
	 */
	public double gunnerFov = Math.toRadians(6.0), gunnerGain = 10.0, cmdFov = Math.toRadians(30.0), cmdGain = 1.6, driverFov = Math.toRadians(50.0),
			driverGain = 0.5, nearAware = 15.0;
	/**
	 * Awareness per second = cone gain × size × motion × concealment × muzzle flash × cue / (1 + (d / spotHalf)²); spotted at 1.
	 * A still person in the open at 300 m: about 0.5 s in the gunner's sight, 3 s in the commander's look.
	 */
	public double spotHalf = 150.0, sizeFoot = 1.0, sizeHull = 3.0, moveWalk = 1.0, moveFast = 4.0, gainWalk = 2.0, gainFast = 3.0;
	/** A shot's flash multiplies the gain for {@code flashTicks}; looking where a track / sound / report says (within {@code cueRadius}) by {@code cueGain}. */
	public double flashGain = 8.0, cueGain = 3.0, cueRadius = 25.0;
	public int flashTicks = 40;
	/** Awareness lost per second while not gaining; line-of-sight checks per sense tick (tracked targets first); a tracked target keeps its last verdict this long. */
	public double awareDecay = 0.5;
	public int visionRays = 3, trackHold = 20;
	/**
	 * Hearing (m): a shot (any gun), an engine (a moving / idling hull), a running / walking person. The fix lands within
	 * {@code hearErr} × distance (at most {@code hearErrMax}) of the source; a report (campaign / test intel) within its own error.
	 */
	public double hearGun = 600.0, hearEngine = 160.0, hearIdle = 60.0, hearSprint = 24.0, hearWalk = 10.0, hearErr = 0.08, hearErrMax = 30.0;
	/** A target never seen (only heard / reported) is closed with this long after the last cue before the search starts. */
	public int cueLost = 1200;
	/** A target seen standing still is remembered this many times {@code memoryTtl} (vision on). */
	public int stillMemory = 4;
	/**
	 * Scanning with no target in sight: the turret looks along {@code scanOffsets} round the threat axis, {@code scanDwell} ticks a sector,
	 * the commander one sector ahead; while engaging, the commander watches {@code engageScan} round the target. Turret laid {@code scanRange} m out.
	 */
	public double[] scanOffsets = {0.0, Math.toRadians(40.0), Math.toRadians(-40.0), Math.toRadians(80.0), Math.toRadians(-80.0)};
	public double[] engageScan = {Math.toRadians(50.0), Math.toRadians(-50.0), Math.toRadians(100.0), Math.toRadians(-100.0)};
	public int scanDwell = 50;
	public double scanRange = 120.0;
	/**
	 * Search round the last position (vision on): {@code searchSteps} points on a {@code searchRing} m circle, each looked from for
	 * {@code searchLook} ticks once reached, at most {@code searchStepTicks} per point.
	 */
	public int searchSteps = 4, searchStepTicks = 300, searchLook = 40;
	public double searchRing = 25.0;
	// ---- GV-14 aggression (user 11-03: "它老躲，打不着 / 太闷 / 不够凶") ----
	/** Reload cover only once hurt below this health (a healthy tank stays on its spot between rounds). */
	public double peekHp = 0.7;
	// ---- GV-21 WoT-style duel (user 11-12: "要做到WOT坦克世界那种ai") ----
	/**
	 * Hit in the open with a round in the breech and the shooter in sight: answer first - its gun is reloading now (bench 11-12
	 * wenc_town: hit at 65 m, loaded, it drove 63 m to a scoot spot at 1-2 m/s under the gun and screened its own shot with smoke; first
	 * round 10 s later). The move (and its smoke) comes once our round is away, or after {@code answerTicks} without one.
	 */
	public boolean returnFire = false;
	public int answerTicks = 40;
	/**
	 * The target slipped out of sight within {@code rePeekTicks} of our last clear sight of it, the gun loaded: back onto where we saw it
	 * from (at most {@code rePeekMax} m; bench 11-12 wenc_town: braking past a corner 1.5 m it stood 3 s blind, then searched).
	 */
	public boolean rePeek = false;
	public int rePeekTicks = 60;
	public double rePeekMax = 8.0, rePeekMin = 1.5;
	/**
	 * Firing spots whose gun line the gun cannot reach from the hull standing on the slope there (degrees relative to the hull; the T-72's
	 * table floor is 13-24° down, 13 over the rear deck: the shallowest; +14 up) are refused, and a spot where the gun reports its limit
	 * is left. {@code hullHalfLength}: the slope under the hull is read over this far each side along the target bearing.
	 */
	public boolean depressCheck = true;
	public double gunDepression = 13.0, gunElevation = 14.0, hullHalfLength = 4.0;
	/** Ticks the gun may report its limit on a spot with the target in sight before the spot is given up. */
	public int limitTicks = 20;
	/** GV-21: leave a spot where the gun reports its limit for limitTicks (off: the spot search's depressCheck is enough; the move crossed a mate's lane). */
	public boolean limitMove = false;
	/** GV-21: a hit taken while backing into reload cover does not turn it into a scoot (the cover is the move). */
	public boolean peekKeep = false;
	/** GV-21: a round only when a clear line was confirmed within this many ticks (0 = the held sight is enough, as before). */
	public int fireLosAge = 0;
	/** GV-21: on a spot where the eye sees the target over a wall the gun line cannot clear: leave it after limitTicks too (with depressCheck). */
	public boolean gunBlockMove = false;
	/** GV-21: after a round taken into reload cover, the next one only from a standing hull (stillSpeed). */
	public boolean peekStill = false;
	public double peekStillSpeed = 0.3;
	/** GV-21: the fire gate's gun line checked like the firing-spot search's (from the trunnion with gunClearance). */
	public boolean fireLineStrict = false;
	/** GV-21 pressure: a person in sight and in reach from where the hull stands is fought from here before a spot is searched. */
	public boolean fightWhereSeen = true;
	// ---- GV-15 missiles (IFV heavy RCWS) ----
	/** Missiles in use, and the range band they are fired in (m; the RCWS lock reaches 256 blocks along the barrel). */
	public boolean missiles;
	public double missileMin = 50.0, missileMax = 240.0;
	// ---- GV-21 (user 11-13 "打墙压制和并列机枪都加上") ----
	/**
	 * Coaxial MG ({@link GroundCoax}): on a person in sight within {@code coaxRange} m, the main gun laid within {@code coaxCone}°; bursts
	 * of coaxBurst rounds coaxGap ticks apart, coaxPause between bursts, a coaxBelt-round belt changed in coaxReload ticks, coaxAmmo in all;
	 * each round scattered coaxSigma° and doing coaxDamage to what it hits (a player has 20; armour applies).
	 */
	public boolean coax = true;
	public double coaxRange = 350.0, coaxCone = 3.0, coaxSigma = 0.35;
	public int coaxBurst = 8, coaxGap = 2, coaxPause = 16, coaxBelt = 250, coaxReload = 160, coaxAmmo = 2000;
	public float coaxDamage = 5.0f;
	/**
	 * HE suppression: a person seen in the last {@code suppressAge} ticks who went out of sight behind cover - the gun line to its last
	 * spot cut by the ground within {@code suppressNear} m of it (its cover, not a crest in front of us, at least suppressMinDist m out) -
	 * gets up to {@code suppressRounds} HE rounds into that cover while the tank closes or flanks. Never at a heard or reported spot.
	 * {@code heVsPersons}: the gun loads HE while its target is a person (AP against hulls).
	 */
	public boolean suppress = true, heVsPersons = true;
	public int suppressAge = 160, suppressRounds = 2;
	public double suppressNear = 8.0, suppressMinDist = 20.0, suppressLead = 2.0, suppressLeadMax = 6.0;
	// ---- GV-21 P3 team play (user 11-14 "坦克之间的协同") ----
	/**
	 * A hull a member saw destroyed (gone in plain sight) goes over the platoon net: a mate that does not see it itself drops its track at
	 * once instead of searching its last spot (bench grp3v3_urban: two mates searched a wreck for 25 s). Kept {@code killedTtl} ticks.
	 */
	public boolean shareKills = true;
	public int killedTtl = 1200;
	/**
	 * Fire distribution (user 11-14 "协同"): of the armed hulls in our own sight, one no platoon mate engages scores {@code spreadBonus} -
	 * no enemy gun fires unopposed while two of ours shoot one hull. AI-vs-AI 3v3 (with shareKills) against the old rules 20-10-2 over 32
	 * fights (killed 75, lost 55); against three still gunners never worse, faster.
	 */
	public boolean spread = true;
	public double spreadBonus = 1.0;
	/**
	 * Focus fire (off): a hull in our own sight that mates engage scores {@code focusBonus} per such mate (at most two). On hulls we only
	 * know of it turned the gun away from the one in front of it (AI-vs-AI 10-19); own sight only it is a wash (16-14), and distribution
	 * beats it 18-12.
	 */
	public boolean focus = false;
	public double focusBonus = 1.0;
	/**
	 * A firing spot standing in a mate's line of fire to our target costs {@code laneCost} as one with a mate in our own line does. Off: no
	 * gain against still gunners, AI-vs-AI 3v3 13-17 (lost 69 for 62 even).
	 */
	public boolean laneBack = false;
	/**
	 * The flank point at about the current range (clamped to flankRangeMin..flankRange) rather than flankRange (a town is narrower than
	 * 250 m: the point fell outside it); no flank spot for {@code flankGiveUp} ticks → fight from an ordinary spot, no flank on that target
	 * for {@code flankBan} ticks.
	 */
	public boolean flankNear = false;   // off: the town 3v3 / 3v1 got worse (the flankers drove round the block alone and were picked off)
	public double flankRangeMin = 80.0;
	public int flankGiveUp = 160, flankBan = 600;

	/**
	 * GV-15: the infantry fighting vehicle with the heavy autocannon RCWS (user 11-03): autocannon to 220 m (CBC 200 m/s round, 2 rounds
	 * a second, 100 a box), anti-tank missiles 50–240 m; a burst of 30 rounds before moving on, no reload cover (the box reloads, not a
	 * round per shot); lower hull and weaker armour than the T-72 — no angled stance, it breaks contact earlier.
	 */
	public static GroundTacRules ifv() {
		GroundTacRules r = new GroundTacRules();
		r.rangeMax = 220.0;
		r.rangePrefer = 160.0;
		r.rangeMin = 40.0;
		r.fireMin = 8.0;
		r.scootShots = 30;
		r.reloadTicks = 10;
		r.gunHeight = 2.4;
		r.eyeHeight = 2.8;
		r.coverHeight = 2.9;
		r.angleOffset = 0.0;
		r.breakHp = 0.55;
		r.missiles = true;
		r.moveFire = false;   // GV-17 was trained on the T-72 duels only
		// GV-18 was trained on T-72 vs T-72 only: the IFV keeps the values before it
		r.reengageHp = 0.3;
		r.lostAfter = 160;
		r.emptyLook = Integer.MAX_VALUE;
		r.breakHold = 200;
		r.scootApproachMax = 1000.0;
		// GV-21 was trained on the T-72 (its gun table, its reload): the IFV keeps the values before it
		r.rePeek = false;
		r.depressCheck = false;
		// GV-21: the IFV's autocannon is its own anti-personnel gun (no coax, no HE swap); suppression rounds stay the T-72's
		r.coax = false;
		r.suppress = false;
		r.heVsPersons = false;
		return r;
	}

	/**
	 * GV-10 轮式步战车（ifv_wheeled.nbt，ACV 式 6×6）：同 {@link #ifv()}，车更高——车顶 3.5 m、武器站在车顶上（炮管离地约 4.9 m）；
	 * 汽车不能原地转向：不按车体正面对威胁（{@code angleOffset} 本来就是 0，车体朝向不影响机炮）。
	 */
	public static GroundTacRules ifvWheeled() {
		GroundTacRules r = ifv();
		r.gunHeight = 4.9;
		r.eyeHeight = 5.0;
		r.coverHeight = 3.6;
		return r;
	}
}

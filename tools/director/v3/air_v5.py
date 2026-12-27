"""Camera paths for the sealed V3m recording. All times are source ticks."""

from pickup_gate import shot
from release import require


def cameras():
    from reproject import at

    bomb = "proj_803a2a68-c4d2-4410-b882-d3a4572d69a1"
    shell = "proj_75448307-265e-4e40-8538-021102c79866"
    # The six paired spectacle/blast packets run north from z=-6 to -58.
    # Approach from the west and keep the entire ripple in one continuous shot.
    air = [
        shot("strafe", 542, 569, 45, at(-58, 162, 198), at(-56, 154, 161), at(63, 147, 180), -2),
        shot("flight", 569, 585, 46, at(39, 149, 89), at(43, 146, 61), "ship_10", -2),
        shot("bomb", 585, 618, 55, at(62, 136, 65), at(63, 104, 26), bomb),
        shot("strike", 618, 728, 57, at(26, 87, 27), at(34, 78, -37), at(76, 76, -28)),
    ]
    # Record the entire flash on the gun. Shell 75448307 reaches the N54 at t2605.
    # Hold the same flank through ejection and rising smoke.
    armour = [
        shot("tubes", 2570, 2605, 48, at(1, 77, -14), at(-5, 76, -10), at(-14.5, 76, -3), -2),
        shot("impactSide", 2605, 2725, 47, at(-43, 76, -24), at(-39, 81, -20), at(-17, 78, -33)),
        shot("pull", 2725, 2799, 50, at(10, 85, -21), at(12, 130, -10), at(-19, 78, -46)),
    ]
    armour[-1][2]["archetype"] = "aftermath_pullback"
    for run in (air, armour):
        require(all(a[1] == b[0] for a, b in zip(run, run[1:])), "source clock gap")
    shots = air + armour
    # pickup_gate.issue derives playback speed from total ticks / 415.
    require(sum(b - a for a, b, _ in shots) == 415, "expected real-time source clock")
    # Fresh ground coverage after removing floating timber, with the same archived drill.
    # Preroll the resident chunks before using an image in the cut.
    ground = [
        shot("approach", 2, 58, 77, at(-138, 131, -82), at(-90, 87, -51), at(5, 72, 7)),
        shot("trench", 58, 167, 79, at(-90, 82, -51), at(85, 76, -52), at(0, 73, -20), -2),
        shot("shoulder", 1847, 1899, 61, at(-17.8, 72.4, 33.3), at(-19.3, 73.35, 32.1), at(-38, 72, 28)),
    ]
    squad = [shot("squad", 30, 109, 61, at(-43, 75.1, 145), at(-40, 73.85, 126), at(-35.5, 72.6, 117)),
             shot("pair", 632, 662, 52, at(66, 160, 179), at(63, 170, 111), "ship_10", -3)]
    # Project the same four ticks from the moving shell in a separate pass.
    squad.append((2601, 2605, dict(camId="bridge", archetype="projectile_bridge", fov=63,
                                   followEntity=shell, localOffset=[2, 1.6, -8],
                                   avoidOcclusion=False, smoothTauSec=.025)))
    return [ground, squad, shots]

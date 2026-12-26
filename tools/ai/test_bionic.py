"""JDK 17, no game. Exercise campaign allocation, old saves and the squad radio clock."""
from pathlib import Path
from subprocess import run
from tempfile import TemporaryDirectory


HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
BASE = ROOT / "src/main/java/com/yourname/radaraddon/campaign"
SOLDIER = BASE / "soldier"


def main():
    sources = [BASE / (name + ".java") for name in ("CityDefense", "CityCorps", "MotorRoster")]
    sources += [SOLDIER / (name + ".java") for name in (
        "BionicMark", "BionicMask", "SquadStress", "SquadMind", "SquadMood", "SquadProfile",
        "SquadTemplate", "MotorSquad", "MechanizedSquad", "SoldierKind", "SoldierGround",
        "SoldierSquads", "SoldierSide", "SoldierPose", "BionicFormation", "SoldierPathBudget",
        "SoldierTargets", "SoldierContact", "SoldierRocket", "SoldierGrenadeBallistics")]
    with TemporaryDirectory() as out:
        run(["javac", "--release", "17", "-encoding", "UTF-8", "-d", out,
             *sources, HERE / "BionicChecks.java", HERE / "BionicSquadChecks.java"], check=True)
        for name in ("BionicChecks", "soldier.BionicSquadChecks"):
            run(["java", "-ea", "-cp", out, "com.yourname.radaraddon.campaign." + name],
                cwd=ROOT, check=True)


if __name__ == "__main__":
    main()

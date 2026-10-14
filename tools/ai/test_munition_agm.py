"""AGM A11 source contract: catalog kinds 6-9 and managed ticks skip trail/super.tick."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon"


def main():
    types = (ROOT / "munition/runtime/MunitionTypes.java").read_text(encoding="utf-8")
    for kind, ident in (
        ("KIND_AGM1", "radaraddon:agm_1tanshe"),
        ("KIND_AGM2", "radaraddon:agm_2tanshe"),
        ("KIND_AGM3", "radaraddon:agm_3tanshe"),
        ("KIND_AGM4", "radaraddon:agm_4tanshe"),
    ):
        assert ident in types, ident
        assert kind in types, kind
    assert "AgmCommand::observe" in types
    assert "prototypeAgm()" in types
    cmd = (ROOT / "munition/runtime/AgmCommand.java").read_text(encoding="utf-8")
    assert "command.guidance" in cmd
    assert "setDeltaMovement" not in cmd
    assert "super.tick()" not in cmd
    for name, trail in (
        ("Agm1tansheEntity", "Agm1trailProcedure"),
        ("Agm2tansheEntity", "Agm2trailProcedure"),
        ("Agm3tansheEntity", "Agm1trailProcedure"),
        ("Agm4tansheEntity", "Agm2trailProcedure"),
    ):
        src = (ROOT / "bread/entity" / f"{name}.java").read_text(encoding="utf-8")
        assert "MunitionRuntime.entityTick(this)" in src, name
        tick = src[src.index("public void tick()") :]
        assert tick.index("entityTick(this)") < tick.index("super.tick()"), name
        assert tick.index("entityTick(this)") < tick.index(trail), name
        assert "return;" in tick.split("super.tick()")[0], name
        assert "MunitionRuntime.managed(this)" in src, name
        assert "MunitionRuntime.interceptImpact" in src, name
    print("PASS AGM A11 catalog and no-double-tick source contract")


if __name__ == "__main__":
    main()

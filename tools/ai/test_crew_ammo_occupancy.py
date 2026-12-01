"""Run the production ram latch, load-cycle rules and occupancy policy without a game bench."""
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
JAVA = r'''
import com.yourname.radaraddon.crew.CrewAmmoLock;
import com.yourname.radaraddon.turret.TurretCrewRules;
import static com.yourname.radaraddon.crew.backend.CrewAutoloaderRules.*;

public class CrewAmmoOccupancyTest {
    static int checks;
    static void check(boolean ok, String why) {
        checks++;
        if (!ok) throw new AssertionError(why);
    }
    static void cycle(boolean big, int align) {
        CrewAmmoLock lock = new CrewAmmoLock();
        int phase = SELECT, ticks = 0, ramAt = -1, bore = BORE_EMPTY, inserted = 0;
        for (int time = 0; time < 2000; time++) {
            int[] r = step(phase, ticks, 8, true, true, bore, ramAt < 0 ? -1 : ticks - ramAt, BREECH_OPEN, align, big);
            if (r[0] != phase) { phase = r[0]; ticks = 0; ramAt = -1; } else ticks++;
            if (r[1] == A_RAM_SHOT || r[1] == A_RAM_CHARGE) {
                bore = r[1] == A_RAM_SHOT ? BORE_SHOT : BORE_READY;
                inserted++;
                ramAt = ticks;
                lock.ramStarted();
            }
            check(lock.locked() == (inserted > 0), "lock boundary, phase " + phase);
            if (r[1] == A_DONE) break;
        }
        check(phase == IDLE && inserted == 2 && bore == BORE_READY, "real cycle consumes one projectile and one charge");
        check(lock.locked(), "completed cycle must stay locked");
        CrewAmmoLock restored = new CrewAmmoLock();
        restored.restore(lock.locked());
        check(restored.locked(), "save/reload or stow cannot unlock");
        restored.fired();
        check(!restored.locked(), "actual firing unlocks");
    }
    public static void main(String[] args) {
        cycle(false, -1); cycle(true, -1); cycle(false, 5); cycle(true, 5);
        CrewAmmoLock lock = new CrewAmmoLock();
        for (int t = 0; t < 10; t++) {
            int[] waiting = step(RAM_PROJECTILE, t, 1, true, true, BORE_EMPTY, -1, BREECH_CLOSED);
            check(waiting[1] != A_RAM_SHOT && !lock.locked(), "waiting for breech is not pushing");
        }
        for (int phase = SELECT; phase <= ALIGN; phase++) {
            lock.restore(false);
            step(phase, 0, 1, false, true, BORE_EMPTY, -1, BREECH_OPEN);
            check(!lock.locked(), "pre-ram abort keeps selection open");
            lock.ramStarted();
            step(phase, 0, 1, false, true, BORE_SHOT, 0, BREECH_OPEN);
            check(lock.locked(), "post-ram abort keeps latch");
        }
        for (boolean managed : new boolean[]{false, true})
        for (boolean known : new boolean[]{false, true})
        for (boolean occupied : new boolean[]{false, true})
        for (boolean active : new boolean[]{false, true})
        for (boolean stowing : new boolean[]{false, true})
        for (int empty : new int[]{0, 19, 20, 40}) {
            int a = TurretCrewRules.action(managed, known, occupied, active, stowing, empty);
            if (!managed || !known) check(a == 0, "seatless/unknown leaves lifecycle alone");
            else if (occupied && !active) check(a == 1, "any occupied role assembles");
            else if (occupied && stowing) check(a == 3, "reboarding cancels stow");
            else if (occupied) check(a == 0, "occupied stays active");
            else check(a == (active && !stowing && empty >= 20 ? 2 : 0), "empty grace and stow");
        }
        System.out.println("PASS " + checks + " ram/occupancy checks");
    }
}
'''


def main():
    with tempfile.TemporaryDirectory(prefix="crew-ammo-") as temp:
        p = Path(temp)
        test = p / "CrewAmmoOccupancyTest.java"
        test.write_text(JAVA, encoding="utf-8")
        sources = [SRC / "crew/CrewAmmoLock.java", SRC / "crew/CrewAmmoRules.java", SRC / "crew/backend/CrewAutoloaderRules.java", SRC / "crew/backend/CrewAutoloaderGeom.java",
                   SRC / "turret/TurretCrewRules.java", test]
        subprocess.run(["javac", "-encoding", "UTF-8", "-d", temp, *map(str, sources)], check=True)
        subprocess.run(["java", "-cp", temp, "CrewAmmoOccupancyTest"], check=True)

    # Integration guards: do not replace the authoritative latch with a phase-only/client-only test.
    al = (SRC / "crew/backend/CrewAutoloaderBlockEntity.java").read_text(encoding="utf-8")
    assert al.count("ammoLock.ramStarted()") == 2  # both real ram paths, after successful insertion
    assert al.count("ramAt = ticks;\n                ammoLock.ramStarted()") == 2
    assert al.count("ammoLock.fired()") == 1
    choose = al.split("public boolean chooseHe(boolean value)")[1].split("public static CrewAutoloaderBlockEntity forGun")[0]
    assert "if (changed && busy() && !aborted)" in choose  # pressing the already selected kind must not recycle the cassette
    assert choose.index("if (ammoLock.locked()) return false") < choose.index("he = value")
    assert 'tag.putBoolean("AlAmmoLocked", ammoLock.locked())' in al and 'ammoLock.restore(tag.contains("AlAmmoLocked") ? tag.getBoolean("AlAmmoLocked") :' in al
    server = (SRC / "crew/CrewGun.java").read_text(encoding="utf-8")
    assert "selectAmmo(ctl.player(), shipId, next ? 1 : 0)" in server  # old R key shares validation
    assert "seat.seatRole() != CrewSeatAssign.ROLE_GUNNER" in server
    assert "VsPhysics.shipId(ship) != expectedShip" in server
    client = (SRC / "crew/client/CrewAmmoHud.java").read_text(encoding="utf-8")
    assert "seat.seatCell()" in client and "seat.seatPos()" not in client  # synced anchor on client
    assert "TickEvent.Phase.START" in client and "keyHotbarSlots[i].consumeClick()" in client
    print("PASS production integration guards (ram, persistence, legacy key, seat/ship and client anchor)")


if __name__ == "__main__":
    main()

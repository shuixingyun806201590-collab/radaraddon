"""Check the server-side picture separately from cockpit display clipping.

Replay the same on-axis target at a staircase of separations in both orders.
Each step lasts a whole search raster. Reuses the unified kernel fixture's
open-sky world and sealed-loader stub; this is not a VS flight recording.
"""
from pathlib import Path
import tempfile

from kernel_probe import SEAL_STUB, SENSOR, SOURCES
from tier_probe import java_sources
from track_probe import compile_probe, run
from unified_kernel_probe import PROBE as UNIFIED_FIXTURE


CONTROL = r"""
import com.yourname.radaraddon.radar.AirborneRadarProfile;
import com.yourname.radaraddon.radar.AirborneScanRaster;
import com.yourname.radaraddon.sensor.*;

public final class ClosePictureControl {
    private static final int[] DISTANCES = {15, 16, 24, 40, 120, 320, 1000};

    public static void main(String[] args) {
        int cases = 0;
        for (int id = 3; id <= 8; id++) {
            AirborneRadarProfile model = AirborneRadarProfile.fromId(id);
            RadarQuery query = UnifiedKernelProbe.q();
            query.procGain = model.procGain;
            query.multiPrf = model.multiPrf;
            query.oy = 863;
            query.altObsM = 800;
            query.minRange = 16;
            query.elPattern = RadarQuery.EL_PENCIL;
            int sweep = AirborneScanRaster.frameTicks(model.defaultAzHalf, model.defaultElHalf, model.dwellTicks);
            long tick = 0;
            for (boolean approach : new boolean[]{true, false}) {
                for (int i = 0; i < DISTANCES.length; i++) {
                    int distance = DISTANCES[approach ? DISTANCES.length - 1 - i : i];
                    boolean listed = false;
                    for (int elapsed = 0; elapsed < sweep; elapsed += model.dwellTicks) {
                        tick += model.dwellTicks;
                        query.worldTick = tick;
                        float[] cell = AirborneScanRaster.dwell(tick, model.defaultAzHalf, model.defaultElHalf, model.dwellTicks);
                        query.headingDeg = cell[0];
                        query.halfAzDeg = cell[1];
                        query.pitchDeg = cell[2];
                        query.halfElDeg = query.elBelowDeg = cell[3];
                        query.trace = new RadarDetectionTrace(42);
                        SensorBody target = UnifiedKernelProbe.body(query, distance, 48);
                        RadarFrame frame = UnifiedKernelProbe.frame(query, target);
                        listed |= frame.spanOf(42) != null && query.trace.airborneAccepted;
                    }
                    if (listed != (distance >= query.minRange)) {
                        throw new AssertionError("model=" + id + " approach=" + approach + " distance=" + distance + " listed=" + listed);
                    }
                    cases++;
                }
            }
        }
        System.out.printf("PASS %d kernel/raster cases across six fits; 16/24/40/120/320/1000 present and 15 excluded in both orders.%n", cases);
    }
}
"""


def main():
    root = Path(__file__).resolve().parents[3]
    sources = java_sources(root, SENSOR, (*SOURCES, "RadarJamRules", "JamLockState"))
    sources += java_sources(root, "com.yourname.radaraddon.radar", ("AirborneRadarProfile", "AirborneScanRaster"))
    with tempfile.TemporaryDirectory() as temp:
        output = compile_probe(Path(temp), sources, {
            "SealLoad": SEAL_STUB,
            "UnifiedKernelProbe": UNIFIED_FIXTURE,
            "ClosePictureControl": CONTROL,
        })
        print(run(["java", "-cp", str(output), "ClosePictureControl"]).stdout.strip())


if __name__ == "__main__":
    main()

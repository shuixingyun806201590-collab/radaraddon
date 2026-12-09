#!/usr/bin/env python3
"""Run the complete production IR scene -> flight tick -> solar gate -> NBT chain with a controlled sky.

Minecraft/VS storage, sunlight direction, propulsion and collision remain fixture
boundaries; the production rack, scene, seeker, flight class and store execute.
"""
import test_ir_flight_handoff as handoff
from test_ir_moving_scene import P, SERVER, STUBS, stub

base_runner = handoff.run_fixture


def run_sun_flight(root, unused_main, extra):
    level_path = (SERVER + "ServerLevel").replace(".", "/") + ".java"
    STUBS[level_path] = STUBS[level_path].replace("public boolean isRaining(){return true;}",
                                               "public boolean isRaining(){return false;}")
    stub(P + "guidance.aam.AamSeekerLogic", """class $ {
        public static Vec3 sun;
        public static Vec3 sunDirection(Level l){return sun;}
        public static boolean isStillIlluminated(ServerLevel l,long ship){return false;}
    }""")
    return base_runner(root, "IrSunFlightChecks", extra)


if __name__ == "__main__":
    handoff.run_fixture = run_sun_flight
    raise SystemExit(handoff.main())

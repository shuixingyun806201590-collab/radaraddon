package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.ai.ground.tac.GroundTacRules;
import java.util.Locale;

/** Real track solver, isolated driver intents. No terrain selection or gun logic is simulated here. */
public final class GuardMotionBench {
    private static final GroundTacRules RULES = new GroundTacRules();
    private GuardMotionBench() {}

    public static void main(String[] args) {
        for (int grade : new int[]{0,8,14}) {
            var terrain = grade == 0 ? GroundBench.flat() : GroundBench.ramp(5,grade,1);
            var tank = new GroundBench.Tank(terrain,0,0,0,0);
            tank.intent = GroundDriveIntent.STOP;
            tank.run(2.5);
            tank.resetStats();
            var start = tank.gs();
            tank.intent = GroundDriveIntent.toPoint(start.x(),start.z()+6,-RULES.reverseSpeed);
            tank.run(2.5);
            double atCutoff = tank.gs().z()-start.z();
            tank.intent = GroundDriveIntent.STOP;
            tank.run(2);
            double setback = tank.gs().z()-start.z();
            tank.intent = GroundDriveIntent.toPoint(start.x()+5,start.z(),RULES.moveFireSpeed);
            tank.run(1);
            double reloadX = tank.gs().x()-start.x();
            tank.run(5.75);
            var finalPose=tank.gs();
            System.out.printf(Locale.ROOT,"grade=%d reverse50=%.2f rest=%.2f x110=%.2f x225=%.2f z225=%.2f roll=%.1f pitch=%.1f%n",
                    grade,atCutoff,setback,reloadX,finalPose.x()-start.x(),finalPose.z()-start.z(),tank.maxRoll,tank.maxPitch);
            if (atCutoff<2.5 || setback>8 || Math.abs(finalPose.x()-start.x()-5)>1.5
                    || Math.abs(finalPose.z()-start.z())>1.5 || tank.maxRoll>30 || tank.maxPitch>32)
                throw new AssertionError("reverse / return on "+grade+" deg grade");
        }
        for (var test:new GroundBench.Scen[]{
                new GroundBench.Scen("march",GroundBench.flat(),0,0,0,50,new double[][]{{0,-175,RULES.marchSpeed}}),
                new GroundBench.Scen("bound",GroundBench.flat(),0,0,0,25,new double[][]{{9,-40,RULES.engageSpeed}}),
                new GroundBench.Scen("down",GroundBench.rampDown(-8,24,8),0,0,0,30,new double[][]{{0,-50,RULES.marchSpeed}}),
                new GroundBench.Scen("bend",GroundBench.flat(),0,0,0,50,new double[][]{{0,-40,12},{14,-65,12},{14,-95,12}})
        }) {
            String stats=GroundBench.runScen(test);
            stats.lines().filter(line->line.matches("M [a-z]+ (arrived|flip|maxRoll|maxPitch|maxV|stuck|overshoot) .*")).forEach(System.out::println);
            if (!stats.contains(" arrived 1.") || stats.contains(" flip 1.") || stats.contains(" stuck 1."))
                throw new AssertionError(test.name);
        }
    }
}

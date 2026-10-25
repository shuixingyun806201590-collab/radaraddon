/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.verr1.controlcraft.foundation.cimulink.game.circuit.CircuitNbt
 *  com.verr1.controlcraft.foundation.cimulink.standalone.eval.Evaluator
 *  com.verr1.controlcraft.foundation.cimulink.standalone.eval.Val
 */
package com.verr1.controlcraft.foundation.cimulink.standalone.projects;

import com.verr1.controlcraft.foundation.cimulink.game.circuit.CircuitNbt;
import com.verr1.controlcraft.foundation.cimulink.standalone.eval.Evaluator;
import com.verr1.controlcraft.foundation.cimulink.standalone.eval.Val;
import java.util.List;
import java.util.Map;

public class Jet {
    private static Evaluator jet() {
        Evaluator eval = new Evaluator();
        Val x = eval.newVal("x");
        Val y = eval.newVal("y");
        Val z = eval.newVal("z");
        List normed = eval.norm(new Val[]{x, y, z});
        Val xn = (Val)normed.get(0);
        Val yn = (Val)normed.get(1);
        Val zn = (Val)normed.get(2);
        Val mag = eval.mag(new Val[]{x, y, z});
        Val ah0 = xn.neg().asin();
        Val av0 = yn.neg().div(ah0.cos()).asin();
        Val sign = eval.orElse(z.greaterThan(0.0), eval.newVal(1.0), eval.newVal(-1.0));
        Val av = av0.mul(new Val[]{sign});
        Val ah = ah0.mul(new Val[]{sign});
        Val th = mag.mul(new Val[]{sign.neg()});
        eval.asOut("av", av).asOut("ah", ah).asOut("th", th);
        return eval;
    }

    public static Evaluator decomposition() {
        Evaluator eval = new Evaluator();
        Val r1 = eval.newVal("r1");
        Val r0 = eval.newVal("r0");
        Val Tx = eval.newVal("Tx");
        Val Ty = eval.newVal("Ty");
        Val Tz = eval.newVal("Tz");
        Val Fz = eval.newVal("Fz");
        Val Tx_r1 = Tx.div(r1);
        Val Tz_r0 = Tz.div(r0);
        Val ly = eval.add(0.5, Tx_r1, -0.5, Tz_r0);
        Val ry = eval.add(0.5, Tx_r1, 0.5, Tz_r0);
        Val lx_rx = Ty.div(r1).mul(0.5);
        Val lz_rz = Fz.mul(0.5);
        eval.asOut("lx", lx_rx).asOut("ly", ly).asOut("lz", lz_rz).asOut("rx", lx_rx).asOut("ry", ry).asOut("rz", lz_rz);
        return eval;
    }

    public static Evaluator input() {
        Evaluator eval = new Evaluator();
        Val roll = eval.newVal("roll");
        Val pitch = eval.newVal("pitch");
        Val yaw = eval.newVal("yaw");
        Val speed = eval.newVal("speed");
        Val G_roll = eval.newVal("G_roll");
        Val G_pitch = eval.newVal("G_pitch");
        Val G_yaw = eval.newVal("G_yaw");
        Val G_v = eval.newVal("G_v");
        Val constant = eval.newVal(1.5);
        Val twz = G_roll.mul(new Val[]{roll.power(constant)});
        Val twy = G_yaw.mul(new Val[]{yaw.power(constant)});
        Val twx = G_pitch.mul(new Val[]{pitch.power(constant)});
        Val tvz = G_v.mul(new Val[]{speed});
        eval.asOut("twz", twz).asOut("twy", twy).asOut("twx", twx).asOut("tvz", tvz);
        return eval;
    }

    public static Evaluator closeRotLoop() {
        Evaluator eval = new Evaluator();
        Val twx = eval.newVal("twx");
        Val twy = eval.newVal("twy");
        Val twz = eval.newVal("twz");
        Val cwx = eval.newVal("cwx");
        Val cwy = eval.newVal("cwy");
        Val cwz = eval.newVal("cwz");
        Val p = eval.newVal("P");
        Val d = eval.newVal("D");
        Val gc = eval.newVal("Gc");
        Val Gtw = p;
        Val Gcw = p.sub(d);
        Val Tx0 = Gtw.mul(new Val[]{twx}).sub(Gcw.mul(new Val[]{cwx}));
        Val Ty0 = Gtw.mul(new Val[]{twy}).sub(Gcw.mul(new Val[]{cwy}));
        Val Tz0 = Gtw.mul(new Val[]{twz}).sub(Gcw.mul(new Val[]{cwz}));
        Val Tx = Tx0.mul(new Val[]{gc});
        Val Ty = Ty0.mul(new Val[]{gc});
        Val Tz = Tz0.mul(new Val[]{gc});
        eval.asOut("Tx", Tx).asOut("Ty", Ty).asOut("Tz", Tz);
        return eval;
    }

    public static Evaluator closeVelLoop() {
        Evaluator eval = new Evaluator();
        Val cv = eval.newVal("cv");
        Val tv = eval.newVal("tv");
        Val gc = eval.newVal("Gc");
        Val Fz = gc.mul(new Val[]{tv.sub(cv)});
        eval.asOut("Fz", Fz);
        return eval;
    }

    public static CircuitNbt create() {
        Evaluator eval = new Evaluator();
        eval.defineSubmodule("attacker", Jet.jet()).defineSubmodule("decomposition", Jet.decomposition()).defineSubmodule("input", Jet.input()).defineSubmodule("closeRotLoop", Jet.closeRotLoop()).defineSubmodule("closeVelLoop", Jet.closeVelLoop());
        Val roll = eval.newVal("roll");
        Val pitch = eval.newVal("pitch");
        Val yaw = eval.newVal("yaw");
        Val speed = eval.newVal("speed");
        Val G_speed = eval.newVal("G_speed");
        Val G_roll = eval.newVal("G_roll");
        Val G_pitch = eval.newVal("G_pitch");
        Val G_yaw = eval.newVal("G_yaw");
        Val cwx = eval.newVal("cwx");
        Val cwy = eval.newVal("cwy");
        Val cwz = eval.newVal("cwz");
        Val cvz = eval.newVal("cvz");
        Val p = eval.newVal("P");
        Val d = eval.newVal("D");
        Val r1 = eval.newVal("r1");
        Val r0 = eval.newVal("r0");
        Val G_rot = eval.newVal("G_rot");
        Val G_vel = eval.newVal("G_mass");
        Map tw_xyz = eval.invoke("input", Map.of("roll", roll, "pitch", pitch, "yaw", yaw, "speed", speed, "G_roll", G_roll, "G_pitch", G_pitch, "G_yaw", G_yaw, "G_v", G_speed));
        Map T_xyz = eval.invoke("closeRotLoop", Map.of("twx", (Val)tw_xyz.get("twx"), "twy", (Val)tw_xyz.get("twy"), "twz", (Val)tw_xyz.get("twz"), "cwx", cwx, "cwy", cwy, "cwz", cwz, "P", p, "D", d, "Gc", G_rot));
        Map F_xyz = eval.invoke("closeVelLoop", Map.of("tv", (Val)tw_xyz.get("tvz"), "cv", cvz, "Gc", G_vel));
        Map rl_xyz = eval.invoke("decomposition", Map.of("r1", r1, "r0", r0, "Tx", (Val)T_xyz.get("Tx"), "Ty", (Val)T_xyz.get("Ty"), "Tz", (Val)T_xyz.get("Tz"), "Fz", (Val)F_xyz.get("Fz")));
        Map out_l = eval.invoke("attacker", Map.of("x", (Val)rl_xyz.get("lx"), "y", (Val)rl_xyz.get("ly"), "z", (Val)rl_xyz.get("lz")));
        Map out_r = eval.invoke("attacker", Map.of("x", (Val)rl_xyz.get("rx"), "y", (Val)rl_xyz.get("ry"), "z", (Val)rl_xyz.get("rz")));
        eval.asOut("av_l", (Val)out_l.get("av")).asOut("ah_l", (Val)out_l.get("ah")).asOut("th_l", (Val)out_l.get("th")).asOut("av_r", (Val)out_r.get("av")).asOut("ah_r", (Val)out_r.get("ah")).asOut("th_r", (Val)out_r.get("th"));
        return eval.evaluate().buildContext();
    }
}

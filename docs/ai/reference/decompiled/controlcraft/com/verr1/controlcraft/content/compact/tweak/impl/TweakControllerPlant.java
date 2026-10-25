/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.getitemfromblock.create_tweaked_controllers.block.TweakedLecternControllerBlockEntity
 */
package com.verr1.controlcraft.content.compact.tweak.impl;

import com.getitemfromblock.create_tweaked_controllers.block.TweakedLecternControllerBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.Plant;

public class TweakControllerPlant
extends Plant {
    private final TweakedLecternControllerBlockEntity lectern;

    public TweakControllerPlant(TweakedLecternControllerBlockEntity lectern) {
        super(new Plant.builder().out("lx", () -> lectern.GetAxis(0)).out("ly", () -> lectern.GetAxis(1)).out("rx", () -> lectern.GetAxis(2)).out("ry", () -> lectern.GetAxis(3)).out("lt", () -> lectern.GetAxis(4)).out("rt", () -> lectern.GetAxis(5)).out("b0", () -> TweakControllerPlant.toDouble(lectern.GetButton(0))).out("b1", () -> TweakControllerPlant.toDouble(lectern.GetButton(1))).out("b2", () -> TweakControllerPlant.toDouble(lectern.GetButton(2))).out("b3", () -> TweakControllerPlant.toDouble(lectern.GetButton(3))).out("b4", () -> TweakControllerPlant.toDouble(lectern.GetButton(4))).out("b5", () -> TweakControllerPlant.toDouble(lectern.GetButton(5))).out("b6", () -> TweakControllerPlant.toDouble(lectern.GetButton(6))).out("b7", () -> TweakControllerPlant.toDouble(lectern.GetButton(7))).out("b8", () -> TweakControllerPlant.toDouble(lectern.GetButton(8))).out("b9", () -> TweakControllerPlant.toDouble(lectern.GetButton(9))).out("b10", () -> TweakControllerPlant.toDouble(lectern.GetButton(10))).out("b11", () -> TweakControllerPlant.toDouble(lectern.GetButton(11))).out("b12", () -> TweakControllerPlant.toDouble(lectern.GetButton(12))).out("b13", () -> TweakControllerPlant.toDouble(lectern.GetButton(13))).out("b14", () -> TweakControllerPlant.toDouble(lectern.GetButton(14))));
        this.lectern = lectern;
    }

    private static double toDouble(boolean b) {
        return b ? 1.0 : 0.0;
    }

    public TweakedLecternControllerBlockEntity plant() {
        return this.lectern;
    }
}


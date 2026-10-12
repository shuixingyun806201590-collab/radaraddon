package com.yourname.radaraddon.navalfc;

import com.yourname.radaraddon.firecontrol.FireControlSolver;
import com.yourname.radaraddon.firecontrol.MunitionProbe;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import com.yourname.radaraddon.firecontrol.MunitionLoadout;

/** 弹药采样。顶层类，禁止做成 SlewBridgeInner 内部类（tick 路径 CNF）。 */
public final class NavalFcShellSample {
    public String majority = "";
    public MunitionLoadout load = MunitionLoadout.manual(FireControlSolver.DEFAULT_CHARGE);
    public Vec3 muzzle = Vec3.ZERO;
    public final List<BlockPos> mounts = new ArrayList<>();
    public final List<String> perMount = new ArrayList<>();
}

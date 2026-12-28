package com.yourname.radaraddon.farshell.client;

import com.yourname.radaraddon.farshell.*;

final class ShellTemplate {
    final long hash;
    final ShellShape shape;
    ShellMesh mesh;
    ShellGpu gpu;
    int users;
    boolean building;
    ShellTemplate(ShellPacket p){hash=p.hash;shape=p.shape;mesh=p.mesh;}
}

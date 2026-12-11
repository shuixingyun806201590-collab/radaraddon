package com.mojang.blaze3d.vertex;
public class PoseStack {
    private final Pose pose = new Pose();
    public Pose last() { return pose; }
    public static final class Pose { private final org.joml.Matrix4f matrix = new org.joml.Matrix4f(); public org.joml.Matrix4f pose() { return matrix; } }
}

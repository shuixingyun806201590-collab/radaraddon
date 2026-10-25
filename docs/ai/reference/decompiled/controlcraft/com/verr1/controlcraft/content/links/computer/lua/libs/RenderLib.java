/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.mojang.blaze3d.vertex.PoseStack
 *  net.minecraft.client.renderer.MultiBufferSource
 *  org.luaj.vm2.LuaTable
 *  org.luaj.vm2.LuaValue
 *  org.luaj.vm2.Varargs
 *  org.luaj.vm2.lib.OneArgFunction
 *  org.luaj.vm2.lib.TwoArgFunction
 *  org.luaj.vm2.lib.VarArgFunction
 *  org.luaj.vm2.lib.ZeroArgFunction
 */
package com.verr1.controlcraft.content.links.computer.lua.libs;

import com.mojang.blaze3d.vertex.PoseStack;
import com.verr1.controlcraft.content.links.computer.ComputerDisplayMetrics;
import com.verr1.controlcraft.content.links.computer.ComputerScreen;
import com.verr1.controlcraft.content.links.computer.lua.render.DrawCircleCmd;
import com.verr1.controlcraft.content.links.computer.lua.render.DrawCircleOutlineCmd;
import com.verr1.controlcraft.content.links.computer.lua.render.DrawLineCmd;
import com.verr1.controlcraft.content.links.computer.lua.render.DrawRectCmd;
import com.verr1.controlcraft.content.links.computer.lua.render.DrawRectOutlineCmd;
import com.verr1.controlcraft.content.links.computer.lua.render.DrawTextCmd;
import com.verr1.controlcraft.content.links.computer.lua.render.RenderCmd;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.minecraft.client.renderer.MultiBufferSource;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.lib.OneArgFunction;
import org.luaj.vm2.lib.TwoArgFunction;
import org.luaj.vm2.lib.VarArgFunction;
import org.luaj.vm2.lib.ZeroArgFunction;

public class RenderLib
extends TwoArgFunction {
    private static final int MIN_RESOLUTION = 1;
    private static final int MAX_RESOLUTION = 4096;
    private static final float MIN_SURFACE_SIZE = 0.05f;
    private static final float MAX_SURFACE_SIZE = 64.0f;
    private static final float DEFAULT_LINE_THICKNESS = 1.0f;
    private static final int DEFAULT_CIRCLE_SEGMENTS = 32;
    private final List<RenderCmd> tempBuffer = new ArrayList<RenderCmd>();
    private final List<DrawCommandBinding> drawCommandBindings = new ArrayList<DrawCommandBinding>();
    private int currentColor = -1;
    private int currentLayer = 0;
    private final ComputerScreen screen;
    private int canvasWidth;
    private int canvasHeight;
    private float surfaceWidth;
    private float surfaceHeight;

    public RenderLib(ComputerScreen screen) {
        this.screen = screen;
        ComputerDisplayMetrics metrics = screen == null ? ComputerDisplayMetrics.DEFAULT : screen.getDisplayMetrics();
        this.canvasWidth = this.clampResolution(metrics.pixelWidth());
        this.canvasHeight = this.clampResolution(metrics.pixelHeight());
        this.surfaceWidth = this.clampSurface(metrics.surfaceWidth());
        this.surfaceHeight = this.clampSurface(metrics.surfaceHeight());
        this.applyMetricsToScreen();
        this.registerBuiltinDrawCommands();
    }

    private void registerBuiltinDrawCommands() {
        this.registerDrawCommand("drawRect", args -> {
            float x = (float)args.checkdouble(1);
            float y = (float)args.checkdouble(2);
            float w = (float)args.checkdouble(3);
            float h = (float)args.checkdouble(4);
            return new DrawRectCmd(x, y, w, h, this.currentColor);
        });
        this.registerDrawCommand("drawText", args -> {
            String text = args.checkjstring(1);
            float x = (float)args.checkdouble(2);
            float y = (float)args.checkdouble(3);
            float scale = args.narg() >= 4 ? (float)args.checkdouble(4) : 1.0f;
            return new DrawTextCmd(text, x, y, scale, this.currentColor);
        });
        this.registerDrawCommand("drawLine", args -> {
            float x0 = (float)args.checkdouble(1);
            float y0 = (float)args.checkdouble(2);
            float x1 = (float)args.checkdouble(3);
            float y1 = (float)args.checkdouble(4);
            float thickness = args.narg() >= 5 ? (float)args.checkdouble(5) : 1.0f;
            return new DrawLineCmd(x0, y0, x1, y1, thickness, this.currentColor);
        });
        this.registerDrawCommand("drawRectOutline", args -> {
            float x = (float)args.checkdouble(1);
            float y = (float)args.checkdouble(2);
            float w = (float)args.checkdouble(3);
            float h = (float)args.checkdouble(4);
            float thickness = args.narg() >= 5 ? (float)args.checkdouble(5) : 1.0f;
            return new DrawRectOutlineCmd(x, y, w, h, thickness, this.currentColor);
        });
        this.registerDrawCommand("drawCircle", args -> {
            float cx = (float)args.checkdouble(1);
            float cy = (float)args.checkdouble(2);
            float radius = (float)args.checkdouble(3);
            int segments = args.narg() >= 4 ? args.checkint(4) : 32;
            return new DrawCircleCmd(cx, cy, radius, segments, this.currentColor);
        });
        this.registerDrawCommand("drawCircleOutline", args -> {
            float cx = (float)args.checkdouble(1);
            float cy = (float)args.checkdouble(2);
            float radius = (float)args.checkdouble(3);
            float thickness = args.narg() >= 4 ? (float)args.checkdouble(4) : 1.0f;
            int segments = args.narg() >= 5 ? args.checkint(5) : 32;
            return new DrawCircleOutlineCmd(cx, cy, radius, thickness, segments, this.currentColor);
        });
    }

    public RenderLib registerDrawCommand(String name, Function<Varargs, RenderCmd> factory) {
        this.drawCommandBindings.add(new DrawCommandBinding(name, factory));
        return this;
    }

    private void bindDrawCommands(LuaValue library) {
        for (final DrawCommandBinding binding : this.drawCommandBindings) {
            library.set(binding.name(), (LuaValue)new VarArgFunction(){

                public Varargs invoke(Varargs args) {
                    RenderCmd cmd = binding.factory().apply(args);
                    if (cmd != null) {
                        RenderLib.this.tempBuffer.add(RenderLib.this.withCurrentLayer(cmd));
                    }
                    return NIL;
                }
            });
        }
    }

    public List<RenderCmd> collectBufferAndClear() {
        ArrayList<RenderCmd> copy = new ArrayList<RenderCmd>(this.tempBuffer);
        this.tempBuffer.clear();
        this.currentLayer = 0;
        return copy;
    }

    public void reset() {
        this.tempBuffer.clear();
        this.currentColor = -1;
        this.currentLayer = 0;
    }

    public LuaValue call(LuaValue modname, LuaValue env) {
        LuaTable library = RenderLib.tableOf();
        library.set("setColor", (LuaValue)new VarArgFunction(){

            public Varargs invoke(Varargs args) {
                int r = RenderLib.this.clampColor(args.checkint(1));
                int g = RenderLib.this.clampColor(args.checkint(2));
                int b = RenderLib.this.clampColor(args.checkint(3));
                int a = args.narg() >= 4 ? RenderLib.this.clampColor(args.checkint(4)) : 255;
                RenderLib.this.currentColor = a << 24 | r << 16 | g << 8 | b;
                return NIL;
            }
        });
        library.set("setAlpha", (LuaValue)new OneArgFunction(){

            public LuaValue call(LuaValue alpha) {
                int a = RenderLib.this.clampColor(alpha.checkint());
                RenderLib.this.currentColor = RenderLib.this.currentColor & 0xFFFFFF | a << 24;
                return NIL;
            }
        });
        library.set("setOpacity", (LuaValue)new OneArgFunction(){

            public LuaValue call(LuaValue opacity) {
                double op = Math.max(0.0, Math.min(1.0, opacity.checkdouble()));
                int a = (int)Math.round(op * 255.0);
                RenderLib.this.currentColor = RenderLib.this.currentColor & 0xFFFFFF | a << 24;
                return NIL;
            }
        });
        library.set("setResolution", (LuaValue)new TwoArgFunction((LuaValue)library){
            final /* synthetic */ LuaValue val$library;
            {
                this.val$library = luaValue;
            }

            public LuaValue call(LuaValue w, LuaValue h) {
                RenderLib.this.canvasWidth = RenderLib.this.clampResolution(w.checkint());
                RenderLib.this.canvasHeight = RenderLib.this.clampResolution(h.checkint());
                RenderLib.this.applyMetricsToScreen();
                RenderLib.this.updateSizeExports(this.val$library);
                return NIL;
            }
        });
        library.set("setSurfaceSize", (LuaValue)new TwoArgFunction(){

            public LuaValue call(LuaValue w, LuaValue h) {
                RenderLib.this.surfaceWidth = RenderLib.this.clampSurface((float)w.checkdouble());
                RenderLib.this.surfaceHeight = RenderLib.this.clampSurface((float)h.checkdouble());
                RenderLib.this.applyMetricsToScreen();
                return NIL;
            }
        });
        library.set("setOffset", (LuaValue)new VarArgFunction(){

            public Varargs invoke(Varargs args) {
                float z;
                float x = args.narg() >= 1 ? (float)args.checkdouble(1) : 0.0f;
                float y = args.narg() >= 2 ? (float)args.checkdouble(2) : 0.0f;
                float f = z = args.narg() >= 3 ? (float)args.checkdouble(3) : 0.0f;
                if (RenderLib.this.screen != null) {
                    RenderLib.this.screen.setRenderOffset(x, y, z);
                }
                return NIL;
            }
        });
        library.set("pushLayer", (LuaValue)new ZeroArgFunction(){

            public LuaValue call() {
                if (RenderLib.this.currentLayer < Integer.MAX_VALUE) {
                    ++RenderLib.this.currentLayer;
                }
                return NIL;
            }
        });
        this.bindDrawCommands((LuaValue)library);
        this.updateSizeExports((LuaValue)library);
        library.set("getWidth", (LuaValue)new ZeroArgFunction(){

            public LuaValue call() {
                return LuaValue.valueOf((int)RenderLib.this.canvasWidth);
            }
        });
        library.set("getHeight", (LuaValue)new ZeroArgFunction(){

            public LuaValue call() {
                return LuaValue.valueOf((int)RenderLib.this.canvasHeight);
            }
        });
        library.set("getSurfaceWidth", (LuaValue)new ZeroArgFunction(){

            public LuaValue call() {
                return LuaValue.valueOf((double)RenderLib.this.surfaceWidth);
            }
        });
        library.set("getSurfaceHeight", (LuaValue)new ZeroArgFunction(){

            public LuaValue call() {
                return LuaValue.valueOf((double)RenderLib.this.surfaceHeight);
            }
        });
        library.set("clear", (LuaValue)new ZeroArgFunction(){

            public LuaValue call() {
                RenderLib.this.tempBuffer.clear();
                RenderLib.this.currentLayer = 0;
                return NIL;
            }
        });
        library.set("submit", (LuaValue)new ZeroArgFunction(){

            public LuaValue call() {
                if (RenderLib.this.screen != null) {
                    RenderLib.this.screen.updateCommands(RenderLib.this.collectBufferAndClear());
                }
                return NIL;
            }
        });
        env.set("render", (LuaValue)library);
        return library;
    }

    private void updateSizeExports(LuaValue library) {
        library.set("width", (LuaValue)LuaValue.valueOf((int)this.canvasWidth));
        library.set("height", (LuaValue)LuaValue.valueOf((int)this.canvasHeight));
    }

    private void applyMetricsToScreen() {
        if (this.screen == null) {
            return;
        }
        this.screen.setDisplayMetrics(new ComputerDisplayMetrics(this.canvasWidth, this.canvasHeight, this.surfaceWidth, this.surfaceHeight));
    }

    private int clampColor(int val) {
        return Math.max(0, Math.min(255, val));
    }

    private int clampResolution(int val) {
        return Math.max(1, Math.min(4096, val));
    }

    private float clampSurface(float val) {
        return Math.max(0.05f, Math.min(64.0f, val));
    }

    private RenderCmd withCurrentLayer(RenderCmd cmd) {
        if (this.currentLayer <= 0) {
            return cmd;
        }
        return new LayeredRenderCmd(this.currentLayer, cmd);
    }

    private record DrawCommandBinding(String name, Function<Varargs, RenderCmd> factory) {
    }

    private record LayeredRenderCmd(int layer, RenderCmd delegate) implements RenderCmd
    {
        @Override
        public void execute(PoseStack ms, MultiBufferSource bufferSource, int light, int overlay, float partialTick) {
            this.delegate.execute(ms, bufferSource, light, overlay, partialTick);
        }
    }
}


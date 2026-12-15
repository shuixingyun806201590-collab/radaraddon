package com.yourname.radaraddon.dhground.client;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.Executor;

/** Loaded only through the build-checked DH mixin. No compile-time linkage to optional classes. */
final class DhGroundObjectAirAccess {
    private static final String CORE = "com.seibel.distanthorizons.core.";
    final Field wrapper, tree, position, data, depth, offset;
    final Method unwrap, create, mark, empty, adjacent, executor, reload;

    DhGroundObjectAirAccess() throws ReflectiveOperationException {
        Class<?> section = Class.forName(CORE + "render.LodRenderSection");
        Class<?> column = Class.forName(CORE + "dataObjects.render.ColumnRenderSource");
        wrapper = section.getDeclaredField("levelWrapper");
        tree = section.getDeclaredField("quadTree");
        wrapper.setAccessible(true);
        tree.setAccessible(true);
        position = section.getField("pos");
        data = column.getField("renderDataContainer");
        depth = column.getField("verticalDataCount");
        offset = column.getField("yOffset");
        unwrap = Class.forName("com.seibel.distanthorizons.api.interfaces.IDhApiUnsafeWrapper").getMethod("getWrappedMcObject");
        create = column.getMethod("createEmpty", long.class, int.class, int.class);
        mark = column.getMethod("markNotEmpty");
        empty = column.getMethod("isEmpty");
        adjacent = Class.forName(CORE + "pos.DhSectionPos").getMethod("getAdjacentPos", long.class, Class.forName(CORE + "enums.EDhDirection"));
        executor = Class.forName(CORE + "util.threading.ThreadPoolUtil").getMethod("getRenderLoadingExecutor");
        reload = tree.getType().getMethod("reloadPos", long.class);
    }

    Executor pool() throws ReflectiveOperationException { return (Executor) executor.invoke(null); }

    DhGroundObjectAirEdges borders(Object source, int minY) throws ReflectiveOperationException {
        if (source == null || offset.getInt(source) != minY || Boolean.TRUE.equals(empty.invoke(source))) return null;
        int layers = depth.getInt(source);
        if (layers < 1 || layers > DhGroundObjectAirEdges.MAX_DEPTH) return null;
        LongArrayList list = (LongArrayList) data.get(source);
        if (list.size() != 4096 * layers) return null;
        return new DhGroundObjectAirEdges(list.elements(), layers);
    }

    Object fill(Object source, long pos, int minY, DhGroundObjectAirColumns[] chunks, int edge,
                DhGroundObjectAirEdges cached) throws ReflectiveOperationException {
        int step = 1 << ((int) (pos & 127) - 6), width = 4 * step;
        if (source == null) source = create.invoke(null, pos, cached == null ? DhGroundObjectAirColumns.DEPTH : cached.depth, minY);
        int layers = depth.getInt(source);
        LongArrayList list = (LongArrayList) data.get(source);
        if (offset.getInt(source) != minY || layers < 1 || list.size() != 4096 * layers) return source;
        long[] array = list.elements();
        if (cached != null) cached.restore(edge, array);
        for (int i = 0; i < chunks.length; i++) {
            int cell = DhGroundObjectAirEdges.index(edge, i, width);
            if (chunks[i] != null) chunks[i].write(array, layers, cell / width * (16 / step), cell % width * (16 / step), step, edge);
        }
        mark.invoke(source);
        return source;
    }
}

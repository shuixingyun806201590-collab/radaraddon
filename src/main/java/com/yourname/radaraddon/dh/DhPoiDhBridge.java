package com.yourname.radaraddon.dh;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Iterator;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;

/** External work is invoked only by DhPoiDhAccess's single bounded worker. */
interface DhPoiDhBridge {
    DhPoiDhContext select(ServerLevel expectedLevel) throws Exception;
    DhPoiDhReply publish(DhPoiDhContext context, ServerLevel level, LevelChunk chunk) throws Exception;
}

record DhPoiDhContext(Object repository, Object proxy, Object wrapper) { }
record DhPoiDhReply(boolean accepted, String detail) { }

/** Common public write API verified against DH 2.4.5-b/API 5.1 and 3.2.0-b/API 7.0.1. */
final class DhPoiReflectiveDhBridge implements DhPoiDhBridge {
    private static final int MAX_LEVEL_WRAPPERS = 64;
    private final ClassLoader loader;
    private Field terrainRepo;
    private Field worldProxy;
    private Field success;
    private Field message;
    private Method levels;
    private Method unwrap;
    private Method loaded;
    private Method readOnly;
    private Method write;
    private Class<?> levelType;
    private boolean resolved;

    DhPoiReflectiveDhBridge(ClassLoader loader) {
        this.loader = loader;
    }

    private Class<?> apiClass(String suffix) throws ClassNotFoundException {
        return Class.forName("com.seibel.distanthorizons.api." + suffix, true, loader);
    }

    private void resolve() throws ReflectiveOperationException {
        if (resolved) return;
        Class<?> api = apiClass("DhApi");
        int major = ((Number) api.getMethod("getApiMajorVersion").invoke(null)).intValue();
        if (major != 5 && major != 7) {
            throw new IllegalStateException("Unsupported DH public API major: " + major);
        }
        Class<?> delayed = apiClass("DhApi$Delayed");
        Class<?> repositoryType = apiClass("interfaces.data.IDhApiTerrainDataRepo");
        Class<?> worldType = apiClass("interfaces.world.IDhApiWorldProxy");
        levelType = apiClass("interfaces.world.IDhApiLevelWrapper");
        Class<?> resultType = apiClass("objects.DhApiResult");
        terrainRepo = delayed.getField("terrainRepo");
        worldProxy = delayed.getField("worldProxy");
        success = resultType.getField("success");
        message = resultType.getField("message");
        levels = worldType.getMethod("getAllLoadedLevelWrappers");
        loaded = worldType.getMethod("worldLoaded");
        readOnly = worldType.getMethod("getReadOnly");
        unwrap = apiClass("interfaces.IDhApiUnsafeWrapper").getMethod("getWrappedMcObject");
        write = repositoryType.getMethod("overwriteChunkDataAsync", levelType, Object[].class);
        resolved = true;
    }

    @Override
    public DhPoiDhContext select(ServerLevel expectedLevel) throws ReflectiveOperationException {
        resolve();
        Object repository = terrainRepo.get(null);
        Object proxy = worldProxy.get(null);
        if (repository == null || proxy == null || !Boolean.TRUE.equals(loaded.invoke(proxy))
                || Boolean.TRUE.equals(readOnly.invoke(proxy))) return null;
        Object candidates = levels.invoke(proxy);
        if (!(candidates instanceof Iterable<?> iterable)) {
            throw new IllegalStateException("DH did not return an Iterable of loaded levels");
        }
        Iterator<?> iterator = iterable.iterator();
        for (int checked = 0; checked < MAX_LEVEL_WRAPPERS && iterator.hasNext(); checked++) {
            Object wrapper = iterator.next();
            if (levelType.isInstance(wrapper) && unwrap.invoke(wrapper) == expectedLevel) {
                return new DhPoiDhContext(repository, proxy, wrapper);
            }
        }
        // No dimension-name fallback: another server or a client level is not this world.
        return null;
    }

    @Override
    public DhPoiDhReply publish(DhPoiDhContext context, ServerLevel level, LevelChunk chunk)
            throws ReflectiveOperationException {
        if (terrainRepo.get(null) != context.repository() || worldProxy.get(null) != context.proxy()
                || !Boolean.TRUE.equals(loaded.invoke(context.proxy()))
                || Boolean.TRUE.equals(readOnly.invoke(context.proxy()))
                || unwrap.invoke(context.wrapper()) != level) {
            return new DhPoiDhReply(false, "DH world or write ownership changed before submission");
        }
        Object result = write.invoke(context.repository(), context.wrapper(), new Object[] {chunk, level});
        if (result == null) return new DhPoiDhReply(false, "DH returned no submission result");
        if (success.getBoolean(result)) {
            return new DhPoiDhReply(true,
                    "DH API accepted the request; LOD storage, client delivery and rendering are unconfirmed");
        }
        Object reason = message.get(result);
        String text = reason instanceof String value ? value : "no explanation";
        return new DhPoiDhReply(false, "DH rejected the request: " + abbreviate(text));
    }

    private static String abbreviate(String text) {
        String oneLine = text.replace('\n', ' ').replace('\r', ' ');
        return oneLine.length() <= 240 ? oneLine : oneLine.substring(0, 240);
    }
}

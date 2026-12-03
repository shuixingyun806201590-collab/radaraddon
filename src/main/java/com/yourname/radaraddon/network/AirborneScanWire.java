package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.AirborneRadarTarget;
import com.yourname.radaraddon.radar.AirborneRadarProfile;
import com.yourname.radaraddon.radar.AirborneCaptureState;
import net.minecraft.network.FriendlyByteBuf;

import java.util.List;

/**
 * AR-1 机载雷达画面包尾（协议 367 起，接在 scanAuto 后面；368 加本机 IFF）：扫描空域、锁定跟踪、光电头瞄、航迹记忆龄。
 * 独立顶层类：包解码路径不得用嵌套类型。客户端用同一份 {@link com.yourname.radaraddon.radar.AirborneScanRaster}
 * 按本地游戏 tick 画波束，不必每 tick 发包。
 */
public final class AirborneScanWire {
    public static final AirborneScanWire EMPTY = new AirborneScanWire(Float.NaN, 0f, 60f, 20f, 60f, 20f,
            0, false, false, 0L, 0);

    /** 本次有效空域中心（世界方位 / 水平俯仰）；NaN = 还没有光栅扫描（STT/HMS/无天线）。 */
    public final float volAzWorld;
    public final float volElWorld;
    /** 有效空域（锁定跟踪时是缩小后的跟踪空域）。 */
    public final float volAzHalf;
    public final float volElHalf;
    /** 玩家设的空域大小。 */
    public final float userAzHalf;
    public final float userElHalf;
    public final int stagger;
    public final boolean following;
    public final boolean eoAim;
    public final long eoLockId;
    /** AR-2（协议 368）：本机 IFF 船码。面板以前读客户端方块缓存，船坞方块不发方块更新，改完显示旧码。 */
    public final int ownIff;
    /** Actual RF fit and availability, independent of cockpit power. */
    public final int profileId;
    public final boolean rfReady;
    /** The fitted radar is sharing dwell time between broad search and the followed track. */
    public final boolean interleaved;
    /** Broad search window stays stable while an interleaved dwell follows a track. */
    public final float userAzWorld;
    public final float userElWorld;
    /** Public server query-budget hint, not a detection limit or an undiscovered contact's distance. Zero is unknown. */
    public final float queryEnvelopeMeters;

    public AirborneScanWire(float volAzWorld, float volElWorld, float volAzHalf, float volElHalf,
                            float userAzHalf, float userElHalf, int stagger, boolean following,
                            boolean eoAim, long eoLockId, int ownIff) {
        this(volAzWorld, volElWorld, volAzHalf, volElHalf, userAzHalf, userElHalf,
                stagger, following, eoAim, eoLockId, ownIff, 0, false);
    }

    public AirborneScanWire(float volAzWorld, float volElWorld, float volAzHalf, float volElHalf,
                            float userAzHalf, float userElHalf, int stagger, boolean following,
                            boolean eoAim, long eoLockId, int ownIff, int profileId, boolean rfReady) {
        this(volAzWorld, volElWorld, volAzHalf, volElHalf, userAzHalf, userElHalf, stagger,
                following, eoAim, eoLockId, ownIff, profileId, rfReady, false);
    }

    public AirborneScanWire(float volAzWorld, float volElWorld, float volAzHalf, float volElHalf,
                            float userAzHalf, float userElHalf, int stagger, boolean following,
                            boolean eoAim, long eoLockId, int ownIff, int profileId, boolean rfReady,
                            boolean interleaved) {
        this(volAzWorld, volElWorld, volAzHalf, volElHalf, userAzHalf, userElHalf, stagger, following,
                eoAim, eoLockId, ownIff, profileId, rfReady, interleaved, volAzWorld, volElWorld);
    }

    public AirborneScanWire(float volAzWorld, float volElWorld, float volAzHalf, float volElHalf,
                            float userAzHalf, float userElHalf, int stagger, boolean following,
                            boolean eoAim, long eoLockId, int ownIff, int profileId, boolean rfReady,
                            boolean interleaved, float userAzWorld, float userElWorld) {
        this(volAzWorld, volElWorld, volAzHalf, volElHalf, userAzHalf, userElHalf, stagger, following,
                eoAim, eoLockId, ownIff, profileId, rfReady, interleaved, userAzWorld, userElWorld, 0f);
    }

    public AirborneScanWire(float volAzWorld, float volElWorld, float volAzHalf, float volElHalf,
                            float userAzHalf, float userElHalf, int stagger, boolean following,
                            boolean eoAim, long eoLockId, int ownIff, int profileId, boolean rfReady,
                            boolean interleaved, float userAzWorld, float userElWorld, float queryEnvelopeMeters) {
        this.volAzWorld = volAzWorld;
        this.volElWorld = volElWorld;
        this.volAzHalf = volAzHalf;
        this.volElHalf = volElHalf;
        this.userAzHalf = userAzHalf;
        this.userElHalf = userElHalf;
        this.stagger = stagger;
        this.following = following;
        this.eoAim = eoAim;
        this.eoLockId = eoLockId;
        this.ownIff = ownIff;
        this.profileId = AirborneRadarProfile.isKnownId(profileId) ? profileId : 0;
        this.rfReady = rfReady;
        this.interleaved = interleaved;
        this.userAzWorld = userAzWorld;
        this.userElWorld = userElWorld;
        this.queryEnvelopeMeters = Float.isFinite(queryEnvelopeMeters) ? Math.max(0f, queryEnvelopeMeters) : 0f;
    }

    /** ages 与正文写出的目标一一对应（同样跳过空位置、同样 96 条上限）。 */
    public static void write(FriendlyByteBuf buf, AirborneScanWire w, List<AirborneRadarTarget> targets) {
        AirborneScanWire s = w != null ? w : EMPTY;
        buf.writeFloat(s.volAzWorld);
        buf.writeFloat(s.volElWorld);
        buf.writeFloat(s.volAzHalf);
        buf.writeFloat(s.volElHalf);
        buf.writeFloat(s.userAzHalf);
        buf.writeFloat(s.userElHalf);
        buf.writeByte(s.stagger & 0xff);
        buf.writeBoolean(s.following);
        buf.writeBoolean(s.eoAim);
        buf.writeLong(s.eoLockId);
        buf.writeShort(Math.max(0, Math.min(9999, s.ownIff)));
        buf.writeByte(s.profileId);
        buf.writeBoolean(s.rfReady);
        buf.writeBoolean(s.interleaved);
        buf.writeFloat(s.userAzWorld);
        buf.writeFloat(s.userElWorld);
        buf.writeFloat(s.queryEnvelopeMeters);
        int n = targets == null ? 0 : Math.min(96, targets.size());
        buf.writeByte(n);
        for (int i = 0; i < n; i++) {
            AirborneRadarTarget t = targets.get(i);
            float positionError = t != null ? t.positionErrorMeters() : AirborneCaptureState.MAX_POSITION_ERROR;
            float velocityError = t != null ? t.velocityErrorMps() : AirborneCaptureState.MAX_VELOCITY_ERROR;
            int capture = t != null ? AirborneCaptureState.sanitize(t.captureState()) : AirborneCaptureState.LOST;
            boolean valid = t != null && AirborneCaptureState.validErrors(positionError, velocityError)
                    && capture == t.captureState() && Float.isFinite(t.captureProgress());
            buf.writeByte(Math.max(0, Math.min(255, t != null ? t.memoryAge() : 0)));
            buf.writeByte(Math.round(255f * (valid ? AirborneCaptureState.progress(t.quality()) : 0f)));
            buf.writeByte(valid ? Math.max(0, Math.min(3, t.trackState())) : 3);
            buf.writeByte(valid ? capture : AirborneCaptureState.LOST);
            buf.writeByte(Math.round(255f * (valid ? AirborneCaptureState.progress(t.captureProgress()) : 0f)));
            buf.writeFloat(AirborneCaptureState.positionError(positionError));
            buf.writeFloat(AirborneCaptureState.velocityError(velocityError));
        }
    }

    public static AirborneScanWire read(FriendlyByteBuf buf, int[] agesOut) {
        return read(buf, agesOut, null, null);
    }

    public static AirborneScanWire read(FriendlyByteBuf buf, int[] agesOut, float[] qualityOut, int[] stateOut) {
        return read(buf, agesOut, qualityOut, stateOut, null, null, null, null);
    }

    public static AirborneScanWire read(FriendlyByteBuf buf, int[] agesOut, float[] qualityOut, int[] stateOut,
                                       int[] captureOut, float[] progressOut, float[] positionErrorOut,
                                       float[] velocityErrorOut) {
        float az = buf.readFloat();
        float el = buf.readFloat();
        float ah = buf.readFloat();
        float eh = buf.readFloat();
        float uah = buf.readFloat();
        float ueh = buf.readFloat();
        int stagger = buf.readUnsignedByte();
        boolean following = buf.readBoolean();
        boolean eoAim = buf.readBoolean();
        long eoLock = buf.readLong();
        int ownIff = buf.readUnsignedShort();
        int profileId = buf.readUnsignedByte();
        boolean rfReady = buf.readBoolean();
        boolean interleaved = buf.readBoolean();
        float userAz = buf.readFloat();
        float userEl = buf.readFloat();
        float queryEnvelopeMeters = buf.readFloat();
        int n = buf.readUnsignedByte();
        if (n > 96) throw new IllegalArgumentException("airborne observation count " + n);
        for (int i = 0; i < n; i++) {
            int age = buf.readUnsignedByte();
            float quality = buf.readUnsignedByte() / 255f;
            int state = buf.readUnsignedByte();
            int rawCapture = buf.readUnsignedByte();
            int capture = AirborneCaptureState.sanitize(rawCapture);
            float progress = buf.readUnsignedByte() / 255f;
            float positionError = buf.readFloat();
            float velocityError = buf.readFloat();
            if (state > 3 || capture != rawCapture || !AirborneCaptureState.validErrors(positionError, velocityError)) {
                state = 3;
                quality = 0f;
                capture = AirborneCaptureState.LOST;
                progress = 0f;
            }
            if (agesOut != null && i < agesOut.length) agesOut[i] = age;
            if (qualityOut != null && i < qualityOut.length) qualityOut[i] = quality;
            if (stateOut != null && i < stateOut.length) stateOut[i] = state;
            if (captureOut != null && i < captureOut.length) captureOut[i] = capture;
            if (progressOut != null && i < progressOut.length) progressOut[i] = progress;
            if (positionErrorOut != null && i < positionErrorOut.length)
                positionErrorOut[i] = AirborneCaptureState.positionError(positionError);
            if (velocityErrorOut != null && i < velocityErrorOut.length)
                velocityErrorOut[i] = AirborneCaptureState.velocityError(velocityError);
        }
        return new AirborneScanWire(az, el, ah, eh, uah, ueh, stagger, following, eoAim, eoLock, ownIff,
                profileId, rfReady, interleaved, userAz, userEl, queryEnvelopeMeters);
    }
}

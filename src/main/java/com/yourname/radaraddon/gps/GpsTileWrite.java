package com.yourname.radaraddon.gps;
import java.nio.file.Path;
/** One retained immutable write snapshot. Failed writes retain ownership until a retry succeeds. */
final class GpsTileWrite {
    final Path file;final GpsTileData data;boolean owned;int failures;long retryAt;
    GpsTileWrite(Path file,GpsTileData data){this.file=file;this.data=data;}
}

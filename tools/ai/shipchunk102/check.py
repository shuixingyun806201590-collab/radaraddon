"""Pure-Java short chunk checks and packet/cache entry contracts. No game or network."""
import subprocess
import tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
SRC = HERE.parents[2] / "src/main/java/com/yourname/radaraddon"
CLIENT = SRC / "mixin/client"


def check_entries():
    listener = (CLIENT / "MixinClientPacketListenerShipyardChunk.java").read_text(encoding="utf-8")
    cache = (CLIENT / "MixinClientChunkCacheShipYardGuard.java").read_text(encoding="utf-8")
    for text in (listener, cache):
        assert "ShipChunkPacketCheck.far(" in text
        assert "ShipChunkPacketCheck.SHORT_LIMIT" in text
        assert "ShipChunkPacketCheck.complete(buf.nioBuffer(), level.getSectionsCount()" in text
        assert "Block.BLOCK_STATE_REGISTRY::byId, BlockState::isAir, biomes.size(), biomes::byId" in text
        assert "readableBytes() < 400" not in text and "n < 400" not in text
    assert listener.index("if (!main ||") < listener.index("getReadBuffer()") < listener.index("registryAccess()")
    assert listener.index("ShipChunkPacketCheck.complete") < listener.rindex("radaraddon$chunkPacketStart = 0;") < listener.index("ci.cancel()")
    assert cache.index("ShipChunkPacketCheck.complete") < cache.index("cache.getChunk(x, z, ChunkStatus.FULL, false)")
    print("PASS main-thread validation, cancellation timing and non-loading cache fallback")


if __name__ == "__main__":
    check_entries()
    with tempfile.TemporaryDirectory(dir=HERE, prefix="short-") as out:
        subprocess.run(["javac", "-J-Xmx96m", "-J-XX:ActiveProcessorCount=2", "-proc:none", "--release", "17",
                        "-encoding", "UTF-8", "-d", out, SRC / "vsr/ShipChunkPacketCheck.java",
                        HERE / "ShipChunkPacketChecks.java"], check=True)
        subprocess.run(["java", "-Xmx48m", "-XX:ActiveProcessorCount=2", "-cp", out, "ShipChunkPacketChecks"],
                       check=True)

import dev.ryanhcode.sable.companion.SubLevelAccess;
import dev.ryanhcode.sable.api.physics.PhysicsPipelineBody;
import java.util.UUID;

/** Restricted real-artifact compile check: no Minecraft classes or runtime behavior. */
public final class IdentityApiProbe {
    private IdentityApiProbe() {}
    public static UUID persistentIdentity(SubLevelAccess subLevel) {
        return subLevel.getUniqueId();
    }
    public static String displayName(SubLevelAccess subLevel) {
        return subLevel.getName();
    }
    public static int runtimeIdentity(PhysicsPipelineBody body) {
        return body.getRuntimeId();
    }
    public static boolean removed(PhysicsPipelineBody body) {
        return body.isRemoved();
    }
}

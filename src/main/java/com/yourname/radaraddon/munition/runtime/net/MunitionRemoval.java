package com.yourname.radaraddon.munition.runtime.net;
import java.util.UUID;
/** Generation prevents a late removal from deleting a newly materialized representation. */
public record MunitionRemoval(UUID id, long generation) {}

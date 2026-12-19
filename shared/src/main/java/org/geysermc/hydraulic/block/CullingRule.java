package org.geysermc.hydraulic.block;

import com.google.gson.JsonObject;
import org.jetbrains.annotations.NotNull;

public record CullingRule(@NotNull String modId, @NotNull JsonObject rules) {
}

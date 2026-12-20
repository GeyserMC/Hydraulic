package org.geysermc.hydraulic.storage;

import org.geysermc.hydraulic.Constants;
import org.geysermc.hydraulic.HydraulicImpl;
import org.geysermc.hydraulic.block.Materials;
import org.geysermc.hydraulic.platform.mod.ModInfo;
import org.jetbrains.annotations.NotNull;

import java.nio.file.Path;

/**
 * Stores data relevant to a mod.
 */
public class ModStorage {
    private final Materials materials = new Materials();
    private final Path pack;

    private ModStorage(@NotNull ModInfo mod) {
        this.pack = storagePath(mod).resolve(mod.id() + ".mcpack");
    }

    /**
     * Gets the materials for this mod.
     *
     * @return the materials
     */
    @NotNull
    public Materials materials() {
        return this.materials;
    }

    /**
     * Gets the path to the pack for this mod.
     *
     * @return the path to the pack
     */
    @NotNull
    public Path pack() {
        return this.pack;
    }

    /**
     * Creates the storage for the given mod. Materials are rebuilt every start so they always match the mod's current assets.
     *
     * @param mod the mod
     * @return the mod storage
     */
    public static ModStorage load(@NotNull ModInfo mod) {
        return new ModStorage(mod);
    }

    private static Path storagePath(@NotNull ModInfo mod) {
        return HydraulicImpl.instance().dataFolder(Constants.MOD_ID)
                .resolve("storage")
                .resolve(mod.id());
    }
}

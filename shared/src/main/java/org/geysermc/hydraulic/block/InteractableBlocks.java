package org.geysermc.hydraulic.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.constantpool.ClassEntry;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Works out if a block can be used, by reading its bytecode for overrides of the use methods.
 * <p>
 * Reflection can't be used for this, as listing a class's methods loads every type in their signatures,
 * which fails on a server for blocks with client-only methods.
 */
public final class InteractableBlocks {
    private static final String BLOCK_BEHAVIOUR = BlockBehaviour.class.getName().replace('.', '/');
    private static final Set<String> USE_METHODS = Set.of("useWithoutItem", "useItemOn");
    private static final Map<String, Boolean> CACHE = new ConcurrentHashMap<>();

    /**
     * Checks if a block class, or a class between it and {@link BlockBehaviour}, overrides a use method.
     *
     * @param type the block class
     * @return true if the block can be used
     */
    public static boolean isInteractable(@NotNull Class<? extends Block> type) {
        return overridesUse(type.getName().replace('.', '/'), type.getClassLoader());
    }

    private static boolean overridesUse(@Nullable String name, @NotNull ClassLoader loader) {
        if (name == null || name.equals(BLOCK_BEHAVIOUR)) {
            return false;
        }

        Boolean cached = CACHE.get(name);
        if (cached != null) {
            return cached;
        }

        ClassModel model = null;
        try (InputStream in = loader.getResourceAsStream(name + ".class")) {
            if (in != null) {
                model = ClassFile.of().parse(in.readAllBytes());
            }
        } catch (IOException | RuntimeException e) {
            // An unreadable class is treated as not interactable
        }

        boolean result = model != null
                && (model.methods().stream().anyMatch(method -> USE_METHODS.contains(method.methodName().stringValue()))
                || overridesUse(model.superclass().map(ClassEntry::asInternalName).orElse(null), loader));
        CACHE.put(name, result);
        return result;
    }
}

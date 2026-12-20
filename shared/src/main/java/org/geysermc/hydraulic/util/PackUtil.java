package org.geysermc.hydraulic.util;

import com.google.common.base.Suppliers;
import com.google.common.hash.Hashing;
import com.google.common.hash.HashingOutputStream;
import com.mojang.logging.LogUtils;
import net.kyori.adventure.key.Key;
import org.geysermc.hydraulic.Constants;
import org.geysermc.hydraulic.HydraulicImpl;
import org.geysermc.hydraulic.platform.mod.ModInfo;
import org.geysermc.pack.bedrock.resource.BedrockResourcePack;
import org.geysermc.pack.converter.PackConverter;
import org.geysermc.pack.converter.type.model.ModelStitcher;
import org.geysermc.pack.converter.util.JsonMappings;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import team.unnamed.creative.ResourcePack;
import team.unnamed.creative.model.Model;
import team.unnamed.creative.serialize.minecraft.MinecraftResourcePackReader;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Utility class for packs.
 */
public class PackUtil {
    protected static final Logger LOGGER = LogUtils.getLogger();
    private static final Set<String> GENERATED_METADATA = Set.of("/fabric.mod.json", "/META-INF/mods.toml", "/META-INF/neoforge.mods.toml");
    private static final Supplier<UUID> HYDRAULIC_UUID = Suppliers.memoize(PackUtil::hydraulicUUID);
    private static final Supplier<Set<String>> MAPPED_TEXTURES = Suppliers.memoize(() -> JsonMappings.getMapping("textures").entrySet().stream()
            .map(Map.Entry::getKey)
            .collect(Collectors.toSet()));

    public static String getTextureName(@NotNull String modelName) {
        // TODO Sometimes things end up in the minecraft namespace when they shouldn't.
        //      We should look at the current mods resources to see if we find a match there first
        //      EG: betternether:wall_mushroom_red refrencing both mushroom_red_new (its own) and mushroom_block_inside (mc)
        if (modelName.startsWith(Key.MINECRAFT_NAMESPACE)) {
            String modelValue = modelName.split(":")[1];

            // Need to use the Bedrock value for vanilla textures
            JsonMappings mappings = JsonMappings.getMapping("textures");
            if (mappings != null) {
                String output = mappings.map(modelValue).getFirst();

                String value = output.substring(output.indexOf("/") + 1);

                if (modelValue.equals(output) && !MAPPED_TEXTURES.get().contains(modelValue)) {
                    return value;
                }

                return Constants.MOD_ID + ":" + output;
            }

            return modelValue.substring(modelValue.indexOf("/") + 1);
        }

        return modelName.replace("block/", "").replace("item/", "");
    }

    /**
     * Gets the terrain atlas id of a Java block texture, EG {@code mymod:block/rock} becomes {@code mymod:rock}.
     *
     * @param texture the Java texture
     * @return the terrain atlas id
     */
    @NotNull
    public static String blockTextureId(@NotNull Key texture) {
        return texture.namespace() + ":" + blockTexturePath(texture);
    }

    /**
     * Gets where a Java block texture from the given mod is written to in the Bedrock pack.
     *
     * @param modId the mod id
     * @param texture the Java texture
     * @return the path in the Bedrock pack, without the extension
     */
    @NotNull
    public static String blockTextureLocation(@NotNull String modId, @NotNull Key texture) {
        return String.format(Constants.BEDROCK_TEXTURE_LOCATION, "blocks/" + modId + "/" + blockTexturePath(texture)).replace(".png", "");
    }

    private static String blockTexturePath(@NotNull Key texture) {
        return texture.value().replace("block/", "").replace(".png", "");
    }

    /**
     * Walks the parent chain of the given model upwards using the given provider.
     *
     * @param provider the provider to resolve parent models with
     * @param model the model to walk the parents of
     * @return the model and its parents
     */
    @NotNull
    public static List<Key> modelParents(@NotNull ModelStitcher.Provider provider, @NotNull Model model) {
        List<Key> keys = new ArrayList<>();
        keys.add(model.key());

        Model current = model;
        Key parentKey;
        while ((parentKey = current.parent()) != null) {
            keys.add(parentKey);

            Model parent = provider.model(parentKey);
            if (parent == null) {
                break; // e.g. builtin/generated, which has no model file
            }

            current = parent;
        }

        return keys;
    }

    /**
     * Gets the uuid of a mod's pack, from the mod's files and Hydraulic's, so it changes when either does.
     *
     * @param mod the mod
     * @return the pack uuid
     */
    public static UUID getPackUUID(@NotNull ModInfo mod) {
        return combine(List.of(getModUUID(mod.roots()), HYDRAULIC_UUID.get()));
    }

    private static UUID hydraulicUUID() {
        HydraulicImpl hydraulic = HydraulicImpl.instance();
        List<UUID> hashes = new ArrayList<>(List.of(getModUUID(hydraulic.mod(Constants.MOD_ID).roots())));

        // Outside dev these are bundled in Hydraulic's jar, so already hashed. In dev the mod's roots don't hold shared's classes.
        if (hydraulic.isDev()) {
            Stream.of(HydraulicImpl.class, PackConverter.class, BedrockResourcePack.class, ResourcePack.class, MinecraftResourcePackReader.class)
                .map(PackUtil::codeSource)
                .distinct()
                .map(PackUtil::contentUUID)
                .forEach(hashes::add);
        }

        return combine(hashes);
    }

    private static UUID combine(List<UUID> hashes) {
        return UUID.nameUUIDFromBytes(hashes.stream().map(UUID::toString).collect(Collectors.joining("/")).getBytes(StandardCharsets.UTF_8));
    }

    // Hashes a jar's entries rather than its bytes, as the dev shared jar is rewritten on every launch
    // with a random mod id in its metadata and a generated class, so those are left out
    private static UUID contentUUID(Path source) {
        if (!Files.isRegularFile(source)) {
            return getModUUID(List.of(source));
        }

        try (FileSystem jar = FileSystems.newFileSystem(source)) {
            return hash(List.of(jar.getPath("/")), p -> !GENERATED_METADATA.contains(p.toString()) && !p.toString().startsWith("/generated"));
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read " + source, e);
        }
    }

    private static Path codeSource(Class<?> clazz) {
        try {
            return Path.of(clazz.getProtectionDomain().getCodeSource().getLocation().toURI());
        } catch (URISyntaxException e) {
            throw new IllegalStateException("Failed to find the jar of " + clazz.getName(), e);
        }
    }

    public static UUID getModUUID(Collection<Path> modRoots) {
        return hash(modRoots, p -> true);
    }

    private static UUID hash(Collection<Path> modRoots, Predicate<Path> include) {
        final HashingOutputStream hos = new HashingOutputStream(Hashing.murmur3_128(), OutputStream.nullOutputStream());
        try (Stream<Path> stream = modRoots.parallelStream()) {
            stream.flatMap(IOUtil.uncheckFunction(Files::walk)).filter(include).sorted().forEachOrdered(p -> {
                try {
                    hos.write(p.toString().getBytes(StandardCharsets.UTF_8));
                    if (Files.isRegularFile(p)) {
                        Files.copy(p, hos);
                    }
                } catch (IOException e) {
                    LOGGER.warn("Failed to hash {}", p, e);
                }
            });
        }
        return UUID.nameUUIDFromBytes(hos.hash().asBytes());
    }
}

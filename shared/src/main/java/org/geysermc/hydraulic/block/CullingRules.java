package org.geysermc.hydraulic.block;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.kyori.adventure.key.Key;
import org.geysermc.hydraulic.Constants;
import org.geysermc.hydraulic.util.GeoUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import team.unnamed.creative.base.CubeFace;
import team.unnamed.creative.model.Element;
import team.unnamed.creative.model.ElementFace;
import team.unnamed.creative.model.Model;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Generates Bedrock block culling rules from Java cullfaces.
 * Relies on PackConverter converting each element to a single cube in {@code bone_<index>}.
 *
 * @see <a href="https://wiki.bedrock.dev/blocks/block-culling">Block culling</a>
 */
public final class CullingRules {
    private static final String FORMAT_VERSION = "1.21.80";

    // Only cull one side against the same block, leaving a single face between leaves
    private static final Set<CubeFace> LEAVES_SAME_BLOCK = Set.of(CubeFace.NORTH, CubeFace.WEST, CubeFace.UP);

    // Most modded leaves inherit their elements from this
    public static final Key VANILLA_LEAVES_MODEL = Key.key(Key.MINECRAFT_NAMESPACE, "block/leaves");
    public static final String VANILLA_LEAVES = identifier(VANILLA_LEAVES_MODEL);

    public static final String FLUID = Constants.MOD_ID + ":" + GeoUtil.FLUID_BONE;
    public static final String CUBE = Constants.MOD_ID + ":" + GeoUtil.CUBE_BONE;

    /**
     * Gets the culling rule identifier for a model, using the Hydraulic namespace for vanilla models.
     *
     * @param model the model defining the elements
     * @return the culling rule identifier
     */
    public static @NotNull String identifier(@NotNull Key model) {
        String namespace = model.namespace().equals(Key.MINECRAFT_NAMESPACE) ? Constants.MOD_ID : model.namespace();
        String value = model.value();
        return namespace + ":" + value.substring(value.lastIndexOf('/') + 1);
    }

    /**
     * Gets the resource pack path for culling rules.
     *
     * @param identifier the culling rule identifier
     * @return the path
     */
    public static @NotNull String path(@NotNull String identifier) {
        return "block_culling/" + identifier.replace(':', '.') + ".json";
    }

    /**
     * Creates culling rules from the cullfaces of a model.
     *
     * @param identifier the culling rule identifier
     * @param model the stitched model
     * @param leaves whether the block is leaves
     * @return the culling rules, or null if there are no cullfaces
     */
    public static @Nullable JsonObject create(@NotNull String identifier, @NotNull Model model, boolean leaves) {
        JsonArray rules = new JsonArray();

        List<Element> elements = model.elements();
        for (int i = 0; i < elements.size(); i++) {
            for (Map.Entry<CubeFace, ElementFace> entry : elements.get(i).faces().entrySet()) {
                CubeFace cullFace = entry.getValue().cullFace();
                if (cullFace != null) {
                    rules.add(rule("bone_" + i, entry.getKey(), cullFace, leaves && LEAVES_SAME_BLOCK.contains(cullFace) ? "same_block" : null));
                }
            }
        }

        return rules.isEmpty() ? null : wrap(identifier, rules);
    }

    /**
     * Creates culling rules that hide every face of a single cube against the same block.
     *
     * @param identifier the culling rule identifier
     * @param bone the bone holding the cube
     * @param permutationSides whether side faces only cull against the same permutation, for blocks whose height varies by state
     * @return the culling rules
     */
    public static @NotNull JsonObject sameBlock(@NotNull String identifier, @NotNull String bone, boolean permutationSides) {
        JsonArray rules = new JsonArray();
        for (CubeFace face : CubeFace.values()) {
            boolean side = face != CubeFace.UP && face != CubeFace.DOWN;
            rules.add(rule(bone, face, face, permutationSides && side ? "same_block_permutation" : "same_block"));
        }

        return wrap(identifier, rules);
    }

    /**
     * Creates the culling rules for {@link #VANILLA_LEAVES_MODEL}.
     *
     * @return the culling rules
     */
    public static @NotNull JsonObject vanillaLeaves() {
        JsonArray rules = new JsonArray();
        for (CubeFace face : CubeFace.values()) {
            rules.add(rule("bone_0", face, face, LEAVES_SAME_BLOCK.contains(face) ? "same_block" : null));
        }

        return wrap(VANILLA_LEAVES, rules);
    }

    private static @NotNull JsonObject rule(@NotNull String bone, @NotNull CubeFace face, @NotNull CubeFace cullFace, @Nullable String condition) {
        JsonObject geometryPart = new JsonObject();
        geometryPart.addProperty("bone", bone);
        geometryPart.addProperty("cube", 0);
        geometryPart.addProperty("face", name(face));

        JsonObject rule = new JsonObject();
        rule.add("geometry_part", geometryPart);
        rule.addProperty("direction", name(cullFace));
        if (condition != null) {
            rule.addProperty("condition", condition);
        }

        return rule;
    }

    private static @NotNull JsonObject wrap(@NotNull String identifier, @NotNull JsonArray rules) {
        JsonObject description = new JsonObject();
        description.addProperty("identifier", identifier);

        JsonObject cullingRules = new JsonObject();
        cullingRules.add("description", description);
        cullingRules.add("rules", rules);

        JsonObject root = new JsonObject();
        root.addProperty("format_version", FORMAT_VERSION);
        root.add("minecraft:block_culling_rules", cullingRules);
        return root;
    }

    private static @NotNull String name(@NotNull CubeFace face) {
        return face.name().toLowerCase(Locale.ROOT);
    }
}

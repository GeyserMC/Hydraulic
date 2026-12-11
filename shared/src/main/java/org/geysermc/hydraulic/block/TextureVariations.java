package org.geysermc.hydraulic.block;

import net.kyori.adventure.key.Key;
import net.minecraft.world.level.block.state.BlockState;
import org.geysermc.hydraulic.pack.PackLogListener;
import org.geysermc.hydraulic.pack.context.PackPreProcessContext;
import org.geysermc.hydraulic.util.PackUtil;
import org.geysermc.pack.bedrock.resource.BedrockResourcePack;
import org.geysermc.pack.bedrock.resource.textures.terraintexture.texturedata.textures.Variations;
import org.geysermc.pack.converter.type.model.ModelStitcher;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import team.unnamed.creative.blockstate.Variant;
import team.unnamed.creative.model.Model;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Turns weighted blockstate variants that only differ in textures into Bedrock texture variations,
 * which pick a texture per block position.
 * <p>
 * Bedrock can only vary the texture, not the geometry, so variants that differ in rotation or geometry
 * keep using only the first variant.
 *
 * @see <a href="https://wiki.bedrock.dev/blocks/block-texture-variation">Block Texture Variation</a>
 */
public class TextureVariations {
    // Block state -> texture slot -> terrain atlas id of the variations
    private final Map<BlockState, Map<String, String>> stateSlots = new HashMap<>();
    // Mod id -> terrain atlas id -> the textures to pick between
    private final Map<String, Map<String, List<WeightedTexture>>> modVariations = new HashMap<>();

    /**
     * Collects the texture variations for a block state, if its variants can be expressed as them.
     *
     * @param context the pre process context
     * @param state the block state
     * @param definition the model definition of the state
     * @param materials the materials to look up each variant's textures in
     * @param atlasTextures the non-animated block textures this mod adds to the terrain atlas
     */
    public void collect(@NotNull PackPreProcessContext<?> context, @NotNull BlockState state, @NotNull ModelDefinition definition,
                        @NotNull Materials materials, @NotNull Set<String> atlasTextures) {
        List<Variant> variants = definition.variants();
        if (variants.size() < 2) {
            return;
        }

        List<Map<String, String>> variantTextures = variantTextures(context, definition, materials);
        if (variantTextures == null) {
            return;
        }

        // Work out every slot first, so nothing is registered if one of them can't use variations
        Map<String, List<WeightedTexture>> slotTextures = new HashMap<>();
        for (String slot : variantTextures.getFirst().keySet()) {
            List<WeightedTexture> textures = new ArrayList<>();
            for (int i = 0; i < variants.size(); i++) {
                textures.add(new WeightedTexture(variantTextures.get(i).get(slot), variants.get(i).weight()));
            }

            if (textures.stream().map(WeightedTexture::texture).distinct().count() == 1) {
                continue; // Same texture in every variant
            }

            // Variations can only point at textures in this mod's terrain atlas
            if (!textures.stream().allMatch(texture -> atlasTextures.contains(texture.texture()))) {
                return;
            }

            slotTextures.put(slot, textures);
        }

        if (slotTextures.isEmpty()) {
            return;
        }

        Map<String, String> slots = new HashMap<>();
        slotTextures.forEach((slot, textures) -> slots.put(slot, register(context.mod().id(), textures)));
        this.stateSlots.put(state, slots);
    }

    /**
     * Registers a set of texture variations and gets the terrain atlas id to use for it.
     * <p>
     * Without the texture variation flag the client always uses the first variation, so the set replaces the
     * atlas entry of its first texture. Other blocks using that texture keep showing just it, while blocks with
     * the flag pick between them. Only a different set that also starts with that texture needs its own id.
     */
    @NotNull
    private String register(@NotNull String modId, @NotNull List<WeightedTexture> textures) {
        Map<String, List<WeightedTexture>> variations = this.modVariations.computeIfAbsent(modId, k -> new HashMap<>());

        String id = PackUtil.blockTextureId(Key.key(textures.getFirst().texture()));
        List<WeightedTexture> existing = variations.get(id);
        if (existing != null && !existing.equals(textures)) {
            id += "_variations_" + Integer.toHexString(textures.hashCode());
        }

        variations.put(id, textures);
        return id;
    }

    /**
     * Gets the resolved textures of every variant, or null if the variants differ in more than their textures.
     */
    @Nullable
    private static List<Map<String, String>> variantTextures(@NotNull PackPreProcessContext<?> context, @NotNull ModelDefinition definition,
                                                             @NotNull Materials materials) {
        Variant first = definition.variant();
        PackLogListener logListener = new PackLogListener(context.logger());

        Model firstStitched = null;
        List<Map<String, String>> textures = new ArrayList<>();
        for (Variant variant : definition.variants()) {
            if (variant.x() != first.x() || variant.y() != first.y() || variant.uvLock() != first.uvLock()) {
                return null;
            }

            Model model = variant == first ? definition.model() : context.modelProvider().model(variant.model());
            Model stitched = model == null ? null : new ModelStitcher(context.modelProvider(), model, logListener).stitch();
            if (stitched == null) {
                return null;
            }

            if (firstStitched == null) {
                firstStitched = stitched;
            } else if (!stitched.elements().equals(firstStitched.elements())) {
                return null;
            }

            Materials.Material material = materials.material(model.key().toString());
            if (material == null) {
                material = BlockPackModule.createMaterial(stitched);
                materials.addMaterial(model.key().toString(), material);
            }

            if (!textures.isEmpty() && !material.textures().keySet().equals(textures.getFirst().keySet())) {
                return null;
            }

            textures.add(material.textures());
        }

        return textures;
    }

    /**
     * Gets the terrain atlas id of the texture variations for a texture slot of a block state. The material
     * instance for that slot needs texture variation enabled, otherwise the client always uses the first variation.
     *
     * @param state the block state
     * @param slot the texture slot, EG {@code all} or {@code side}
     * @return the terrain atlas id, or null if the slot has no texture variations
     */
    @Nullable
    public String variationsId(@NotNull BlockState state, @NotNull String slot) {
        return this.stateSlots.getOrDefault(state, Map.of()).get(slot);
    }

    /**
     * Adds the given mod's texture variations to its terrain atlas. This must run after the plain block
     * textures are added, as most variations replace the entry of their first texture.
     *
     * @param modId the mod id
     * @param pack the Bedrock pack of the mod
     */
    public void addTo(@NotNull String modId, @NotNull BedrockResourcePack pack) {
        this.modVariations.getOrDefault(modId, Map.of()).forEach((id, textures) -> {
            List<Variations> variations = new ArrayList<>();
            for (WeightedTexture texture : textures) {
                Variations variation = new Variations();
                variation.path(PackUtil.blockTextureLocation(modId, Key.key(texture.texture())));
                variation.weight(texture.weight());
                variations.add(variation);
            }

            pack.addBlockTexture(id, variations);
        });
    }

    private record WeightedTexture(@NotNull String texture, int weight) {
    }
}

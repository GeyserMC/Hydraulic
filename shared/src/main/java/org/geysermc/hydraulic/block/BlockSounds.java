package org.geysermc.hydraulic.block;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import org.geysermc.pack.bedrock.resource.Blocks;
import org.geysermc.pack.bedrock.resource.Sounds;
import org.geysermc.pack.bedrock.resource.sounds.InteractiveSounds;
import org.geysermc.pack.bedrock.resource.sounds.blocksounds.Events;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// TODO: Move into PackConverter
public final class BlockSounds {
    private static final String DEFAULT_GROUP = "stone";
    private static final String MINECRAFT = "minecraft";

    private static final Map<String, String> RENAMED = Map.ofEntries(
        Map.entry("wool", "cloth"),
        Map.entry("slime_block", "slime"),
        Map.entry("nether_bricks", "nether_brick"),
        Map.entry("netherite_block", "netherite"),
        Map.entry("moss", "moss_block"),
        Map.entry("coral_block", "coral"),
        Map.entry("vine", "vines"),
        Map.entry("weeping_vines", "vines"),
        Map.entry("frogspawn", "frog_spawn"),
        Map.entry("lily_pad", "grass"),
        Map.entry("wet_grass", "grass"),
        Map.entry("crop", "grass"),
        Map.entry("hard_crop", "grass"),
        Map.entry("leaf_litter", "grass"),
        Map.entry("cactus_flower", "grass"),
        Map.entry("rooted_dirt", "dirt"),
        Map.entry("small_dripleaf", "big_dripleaf"),
        Map.entry("nether_ore", "netherrack"),
        Map.entry("gilded_blackstone", "stone"),
        Map.entry("copper_golem_statue", "copper"),
        Map.entry("shelf", "wood"),
        Map.entry("dried_ghast", "stone"),
        Map.entry("cobweb", "normal")
    );

    private final HolderLookup.RegistryLookup<BlockSoundSet> soundSets;

    private final Map<String, Blocks> blocks = new LinkedHashMap<>();
    private final Map<String, org.geysermc.pack.bedrock.resource.sounds.BlockSounds> blockSounds = new LinkedHashMap<>();
    private final Map<String, org.geysermc.pack.bedrock.resource.sounds.interactivesounds.BlockSounds> interactiveSounds = new LinkedHashMap<>();

    private BlockSounds(@NotNull HolderLookup.RegistryLookup<BlockSoundSet> soundSets) {
        this.soundSets = soundSets;
    }

    /**
     * Creates a {@link BlockSounds} for the list of blocks.
     *
     * @param blocks the blocks
     * @param registries the loaded world registries, which hold the block sound sets
     * @return the sounds, to be written to the resource pack
     */
    @NotNull
    public static BlockSounds of(@NotNull List<Block> blocks, @NotNull HolderLookup.Provider registries) {
        BlockSounds sounds = new BlockSounds(registries.lookupOrThrow(Registries.BLOCK_SOUND_SET));
        for (Block block : blocks) {
            Identifier id = BuiltInRegistries.BLOCK.getKey(block);
            Blocks entry = new Blocks();
            entry.sound(block.defaultBlockState().getSounds().map(sounds::group).orElse("normal"));
            sounds.blocks.put(id.toString(), entry);
        }
        return sounds;
    }

    /**
     * Gets the contents of {@code blocks.json}.
     *
     * @return the block definitions by block id, each giving its sound group
     */
    @NotNull
    public Map<String, Blocks> blocks() {
        return this.blocks;
    }

    /**
     * Gets the contents of {@code sounds.json}, defining the sound groups made for sound sets using a
     * mod's own sounds.
     *
     * @return the sound groups, or null if every block uses one of Bedrock's
     */
    @Nullable
    public Sounds sounds() {
        if (this.blockSounds.isEmpty()) {
            return null;
        }

        InteractiveSounds interactive = new InteractiveSounds();
        interactive.blockSounds(this.interactiveSounds);

        Sounds sounds = new Sounds();
        sounds.blockSounds(this.blockSounds);
        sounds.interactiveSounds(interactive);
        return sounds;
    }

    @NotNull
    private String group(@NotNull ResourceKey<BlockSoundSet> key) {
        Identifier id = key.identifier();
        if (id.getNamespace().equals(MINECRAFT)) {
            return RENAMED.getOrDefault(id.getPath(), id.getPath());
        }

        Optional<Holder.Reference<BlockSoundSet>> holder = this.soundSets.get(key);
        if (holder.isEmpty()) {
            return DEFAULT_GROUP;
        }
        BlockSoundSet set = holder.get().value();

        // A sound set made from vanilla sounds plays like the vanilla set it borrows its break sound from.
        Identifier breakSound = set.breakSound().map(BlockSounds::location).orElse(null);
        if (breakSound != null && breakSound.getNamespace().equals(MINECRAFT)) {
            return this.soundSets.listElements()
                .filter(vanilla -> vanilla.key().identifier().getNamespace().equals(MINECRAFT)
                    && vanilla.value().breakSound().map(BlockSounds::location).filter(breakSound::equals).isPresent())
                .map(vanilla -> this.group(vanilla.key()))
                .findFirst()
                .orElse(DEFAULT_GROUP);
        }

        String group = id.getNamespace() + "." + id.getPath().replace('/', '.');
        if (!this.blockSounds.containsKey(group)) {
            this.define(group, set);
        }
        return group;
    }

    // Volumes and pitches as Java scales a sound set's for each event. Sounds are optional now, so
    // only the events the set defines are written.
    private void define(@NotNull String group, @NotNull BlockSoundSet set) {
        float volume = set.volume();
        float pitch = set.pitch();

        Map<String, Events> events = new LinkedHashMap<>();
        set.breakSound().ifPresent(sound -> events.put("break", event(sound, (volume + 1f) / 2f, pitch * 0.8f)));
        set.placeSound().ifPresent(sound -> events.put("place", event(sound, (volume + 1f) / 2f, pitch * 0.8f)));
        set.hitSound().ifPresent(sound -> events.put("hit", event(sound, (volume + 1f) / 8f, pitch * 0.5f)));
        org.geysermc.pack.bedrock.resource.sounds.BlockSounds blockSounds = new org.geysermc.pack.bedrock.resource.sounds.BlockSounds();
        blockSounds.events(events);
        this.blockSounds.put(group, blockSounds);

        Map<String, org.geysermc.pack.bedrock.resource.sounds.interactivesounds.blocksounds.Events> interactive = new LinkedHashMap<>();
        set.stepSound().ifPresent(sound -> interactive.put("step", interactiveEvent(sound, volume * 0.15f, pitch)));
        set.fallSound().ifPresent(sound -> interactive.put("fall", interactiveEvent(sound, volume * 0.5f, pitch * 0.75f)));
        set.stepSound().ifPresent(sound -> interactive.put("jump", interactiveEvent(sound, volume * 0.12f, pitch)));
        set.fallSound().ifPresent(sound -> interactive.put("land", interactiveEvent(sound, volume * 0.18f, pitch)));
        org.geysermc.pack.bedrock.resource.sounds.interactivesounds.BlockSounds interactiveSounds = new org.geysermc.pack.bedrock.resource.sounds.interactivesounds.BlockSounds();
        interactiveSounds.events(interactive);
        this.interactiveSounds.put(group, interactiveSounds);
    }

    @NotNull
    private static Identifier location(@NotNull Holder<SoundEvent> sound) {
        return sound.value().location();
    }

    @NotNull
    private static Events event(@NotNull Holder<SoundEvent> sound, float volume, float pitch) {
        Events event = new Events();
        event.sound(location(sound).toString());
        event.volume(new float[] { volume, volume });
        event.pitch(new float[] { pitch, pitch });
        return event;
    }

    @NotNull
    private static org.geysermc.pack.bedrock.resource.sounds.interactivesounds.blocksounds.Events interactiveEvent(@NotNull Holder<SoundEvent> sound, float volume, float pitch) {
        org.geysermc.pack.bedrock.resource.sounds.interactivesounds.blocksounds.Events event = new org.geysermc.pack.bedrock.resource.sounds.interactivesounds.blocksounds.Events();
        event.sound(location(sound).toString());
        event.volume(new float[] { volume, volume });
        event.pitch(new float[] { pitch, pitch });
        return event;
    }
}

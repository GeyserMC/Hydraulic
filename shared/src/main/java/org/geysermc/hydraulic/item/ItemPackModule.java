package org.geysermc.hydraulic.item;

import com.google.auto.service.AutoService;
import net.kyori.adventure.key.Key;
import net.minecraft.core.DefaultedRegistry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.locale.Language;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.*;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import org.geysermc.geyser.api.event.lifecycle.GeyserDefineCustomItemsEvent;
import org.geysermc.geyser.api.item.custom.v2.CustomItemBedrockOptions;
import org.geysermc.geyser.api.item.custom.v2.NonVanillaCustomItemDefinition;
import org.geysermc.geyser.api.item.custom.v2.component.geyser.GeyserBlockPlacer;
import org.geysermc.geyser.api.item.custom.v2.component.geyser.GeyserChargeable;
import org.geysermc.geyser.api.item.custom.v2.component.geyser.GeyserItemDataComponents;
import org.geysermc.geyser.api.util.Unit;
import org.geysermc.hydraulic.pack.PackLogListener;
import org.geysermc.hydraulic.pack.PackModule;
import org.geysermc.hydraulic.pack.TexturePackModule;
import org.geysermc.hydraulic.pack.context.PackEventContext;
import org.geysermc.hydraulic.pack.context.PackPostProcessContext;
import org.geysermc.hydraulic.pack.context.PackPreProcessContext;
import org.geysermc.hydraulic.component.ComponentConverter;
import org.geysermc.hydraulic.entity.vanilla.VanillaModels;
import org.geysermc.hydraulic.util.HydraulicKey;
import org.geysermc.hydraulic.util.ImageUtil;
import org.geysermc.hydraulic.util.PackUtil;
import org.geysermc.pack.bedrock.resource.BedrockResourcePack;
import org.geysermc.pack.converter.type.model.ModelStitcher;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import team.unnamed.creative.ResourcePack;
import team.unnamed.creative.item.*;
import team.unnamed.creative.item.tint.ConstantTintSource;
import team.unnamed.creative.item.tint.GrassTintSource;
import team.unnamed.creative.item.tint.TintSource;
import team.unnamed.creative.model.Model;
import team.unnamed.creative.model.ModelTexture;
import team.unnamed.creative.texture.Texture;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.*;

@AutoService(PackModule.class)
public class ItemPackModule extends TexturePackModule<ItemPackModule> {
    private final Set<Identifier> itemsWith2dIcon = new LinkedHashSet<>();
    private final Set<Identifier> handheldItems = new LinkedHashSet<>();
    private final Map<String, String> itemBuiltinTexture = new HashMap<>();
    private final Map<String, List<Integer>> itemTints = new HashMap<>();
    private final Set<String> bakedIcons = new HashSet<>();
    private final Map<String, Key> definitionModels = new HashMap<>();
    private BufferedImage grassColormap;

    public ItemPackModule() {
        this.listenOn(GeyserDefineCustomItemsEvent.class, this::onDefineCustomItems);

        this.preProcess(this::preProcess);
        this.postProcess(this::postProcess);
    }

    private void handleModel(@NotNull PackPreProcessContext<ItemPackModule> context, ItemModel itemModel, Identifier itemLocation) {
        if (itemModel instanceof ReferenceItemModel referenceModel) {
            Key modelKey = referenceModel.model();
            this.definitionModels.putIfAbsent(itemLocation.toString(), modelKey);
            Model model = context.modelProvider().model(modelKey);
            if (model == null) {
                context.logger().debug("Could not resolve model {} for item {}", modelKey, itemLocation);
                return;
            }

            // Bedrock icons can't be tinted, so constant and grass tints are baked into the icon instead.
            List<Integer> tints = new ArrayList<>();
            for (TintSource tint : referenceModel.tints()) {
                tints.add(switch (tint) {
                    case ConstantTintSource constant -> constant.tint() & 0xFFFFFF;
                    case GrassTintSource grass -> grassColor(context, grass.temperature(), grass.downfall());
                    default -> null;
                });
            }
            if (tints.stream().anyMatch(Objects::nonNull)) {
                this.itemTints.put(itemLocation.toString(), tints);
            }

            // Build the list of all parents in the model chain
            List<Key> parents = PackUtil.modelParents(context.modelProvider(), model);

            if (parents.contains(Model.ITEM_HANDHELD)) {
                itemsWith2dIcon.add(itemLocation); // item/handheld has the parent item/generated, so lets assume it's 2D
                handheldItems.add(itemLocation);
            } else if (parents.contains(Model.ITEM_GENERATED) || parents.contains(Model.BUILT_IN_GENERATED)) {
                itemsWith2dIcon.add(itemLocation);
            }
        } else if (itemModel instanceof SelectItemModel selectModel) { // See if we can actually do select models here
            handleModel(context, selectModel.fallback(), itemLocation);
        } else if (itemModel instanceof ConditionItemModel conditionModel) {
            handleModel(context, conditionModel.onTrue(), itemLocation);
        } else if (itemModel instanceof CompositeItemModel compositeModel) { // TODO: See if we can stitch together item models, for now this will use just the first model
            List<ItemModel> models = compositeModel.models();
            if (!models.isEmpty()) {
                handleModel(context, models.getFirst(), itemLocation);
            }
        } else if (itemModel instanceof RangeDispatchItemModel rangeDispatchModel) {
            handleModel(context, rangeDispatchModel.fallback(), itemLocation);
        }
    }

    /**
     * Gets the grass colour for the given climate from the vanilla grass colormap, the same way Java does.
     *
     * @param context the pre-process context
     * @param temperature the temperature
     * @param downfall the downfall
     * @return the grass colour in RGB, or null if the colormap couldn't be read
     */
    @Nullable
    private Integer grassColor(@NotNull PackPreProcessContext<ItemPackModule> context, float temperature, float downfall) {
        if (grassColormap == null) {
            Texture texture = context.vanillaPack().texture(Key.key("colormap/grass.png"));
            grassColormap = texture == null ? null : ImageUtil.read(texture.data());
            if (grassColormap == null) {
                return null;
            }
        }

        temperature = Math.clamp(temperature, 0, 1);
        downfall = Math.clamp(downfall, 0, 1) * temperature;
        int x = (int) ((1 - temperature) * 255);
        int y = (int) ((1 - downfall) * 255);
        return grassColormap.getRGB(x, y) & 0xFFFFFF;
    }

    private void preProcess(@NotNull PackPreProcessContext<ItemPackModule> context) {
        for (team.unnamed.creative.item.Item item : context.assets(ResourcePack::items)) {
            Identifier itemLocation = HydraulicKey.of(item.key()).identifier();
            handleModel(context, item.model(), itemLocation);
        }

        List<Item> items = context.registryValues(BuiltInRegistries.ITEM);
        PackLogListener packLogListener = new PackLogListener(context.logger());
        for (Item item : items) {
            Identifier itemLocation = BuiltInRegistries.ITEM.getKey(item);

            Key modelKey = this.definitionModels.get(itemLocation.toString());
            Model baseModel = modelKey == null ? null : context.modelProvider().model(modelKey);
            if (baseModel == null) {
                continue;
            }

            Model model = new ModelStitcher(context.modelProvider(), baseModel, packLogListener).stitch();
            if (model == null) {
                continue;
            }

            List<ModelTexture> layers = model.textures().layers();
            if (layers == null || layers.isEmpty()) {
                continue;
            }

            Key layer0 = layers.getFirst().key();

            boolean vanilla = layer0 != null && layer0.namespace().equals(Key.MINECRAFT_NAMESPACE);
            if ((vanilla || this.itemTints.containsKey(itemLocation.toString())) && canBake(layers)) {
                this.bakedIcons.add(itemLocation.toString());
            } else if (vanilla) {
                itemBuiltinTexture.put(itemLocation.toString(), PackUtil.getTextureName(layer0.toString()));
            }
        }
    }

    private void postProcess(@NotNull PackPostProcessContext<ItemPackModule> context) {
        ResourcePack assets = context.javaResourcePack();
        BedrockResourcePack bedrockPack = context.bedrockResourcePack();

        List<Item> items = context.registryValues(BuiltInRegistries.ITEM);

        context.logger().info("Items to convert: {} in mod {}", items.size(), context.mod().id());

        PackLogListener packLogListener = new PackLogListener(context.logger());
        for (Item item : items) {
            Identifier itemLocation = BuiltInRegistries.ITEM.getKey(item);

            Key modelKey = this.definitionModels.get(itemLocation.toString());
            Model baseModel = modelKey == null ? null : assets.model(modelKey);
            if (baseModel == null) {
                if (!(item instanceof BlockItem)) {
                    context.logger().warn("Item {} has no item model, skipping", itemLocation);
                }
                continue;
            }

            Model model = new ModelStitcher(context.modelProvider(), baseModel, packLogListener).stitch();

            List<ModelTexture> layers = model.textures().layers();
            if (layers == null || layers.isEmpty()) {
                // Don't warn if a block as they can use the block model
                if (!(item instanceof BlockItem)) {
                    context.logger().warn("Item {} has no layer0 texture, skipping", itemLocation);
                }

                continue;
            }

            if (this.bakedIcons.contains(itemLocation.toString())) {
                byte[] icon = bake(assets, layers, this.itemTints.getOrDefault(itemLocation.toString(), List.of()));
                if (icon != null) {
                    String path = "textures/items/" + context.mod().id() + "/baked/" + itemLocation.getPath();
                    bedrockPack.addExtraFile(icon, path + ".png");
                    bedrockPack.addItemTexture(itemLocation.toString(), path);
                    continue;
                }
                context.logger().warn("Could not bake the icon of {}", itemLocation);
            }

            ModelTexture layer0 = layers.getFirst();
            String outputLoc = getOutputFromModel(context, layer0.key()); // TODO: sort this out, layer0.key() can be null, but the method we use doesn't want that

            bedrockPack.addItemTexture(itemLocation.toString(), outputLoc.replace(".png", ""));
        }
    }

    // Every vanilla layer must be one Hydraulic ships, as vanilla textures aren't in the mod's pack.
    private static boolean canBake(@NotNull List<ModelTexture> layers) {
        for (ModelTexture layer : layers) {
            Key key = layer.key();
            if (key == null || key.namespace().equals(Key.MINECRAFT_NAMESPACE) && VanillaModels.texture(key.value()) == null) {
                return false;
            }
        }
        return true;
    }

    @Nullable
    private static byte[] bake(@NotNull ResourcePack assets, @NotNull List<ModelTexture> layers, @NotNull List<Integer> tints) {
        List<byte[]> images = new ArrayList<>(layers.size());
        for (ModelTexture layer : layers) {
            Key key = layer.key();
            byte[] image = null;
            if (key != null && key.namespace().equals(Key.MINECRAFT_NAMESPACE)) {
                image = VanillaModels.texture(key.value());
            } else if (key != null) {
                Texture texture = assets.texture(Key.key(key.namespace(), key.value().endsWith(".png") ? key.value() : key.value() + ".png"));
                try {
                    image = texture == null ? null : texture.data().toByteArray();
                } catch (IOException ignored) {
                }
            }
            if (image == null) {
                return null;
            }
            images.add(image);
        }
        return ItemIcons.bake(images, tints);
    }

    @Override
    public boolean test(@NotNull PackPostProcessContext<ItemPackModule> context) {
        return !context.registryValues(BuiltInRegistries.ITEM).isEmpty();
    }

    private void onDefineCustomItems(PackEventContext<GeyserDefineCustomItemsEvent, ItemPackModule> context) {
        GeyserDefineCustomItemsEvent event = context.event();
        List<Item> items = context.registryValues(BuiltInRegistries.ITEM);

        DefaultedRegistry<Item> registry = BuiltInRegistries.ITEM;
        for (Item item : items) {
            Identifier itemLocation = registry.getKey(item);

            try {
                NonVanillaCustomItemDefinition.Builder customItemDefinition = NonVanillaCustomItemDefinition.builder(
                        org.geysermc.geyser.api.util.Identifier.of(itemLocation.toString()),
                        org.geysermc.geyser.api.util.Identifier.of(itemLocation.toString()),
                        registry.getId(item)
                )
                        .displayName("%" + item.getDescriptionId());

                CustomItemBedrockOptions.Builder customItemOptions = CustomItemBedrockOptions.builder()
                        .allowOffhand(true);

                // Allow minecraft namespace texture to be used (remapped as hydraulic)
                if (itemBuiltinTexture.containsKey(itemLocation.toString())) {
                    customItemOptions.icon(itemBuiltinTexture.get(itemLocation.toString()));
                }

                // Add the icon if it should have an icon
                boolean is2d = itemsWith2dIcon.contains(itemLocation);
                if (is2d || this.bakedIcons.contains(itemLocation.toString())) {
                    customItemOptions.icon(itemLocation.toString());
                }

                // Make it handheld if need be
                if (handheldItems.contains(itemLocation)) {
                    customItemOptions.displayHandheld(true);
                }

                // Set the creative mappings
                CreativeMappings.setup(item, customItemOptions);

                // Set all bedrock components using what java components we have
                ComponentConverter.setGeyserComponents(
                        item.components(),
                        customItemDefinition,
                        customItemOptions
                );

                // Set the needed component for bows to work correctly
                if (item instanceof BowItem) {
                    customItemDefinition.component(
                            GeyserItemDataComponents.CHARGEABLE,
                            GeyserChargeable.builder()
                                    .maxDrawDuration(1f)
                                    .chargeOnDraw(false)
                    );

                    // Include the default icon, this won't change in the hotbar when used but this works the best for now
                    customItemOptions.icon(itemLocation.toString());
                }

                // Set the needed component for crossbows to work correctly
                if (item instanceof CrossbowItem) {
                    customItemDefinition.component(
                            GeyserItemDataComponents.CHARGEABLE,
                            GeyserChargeable.builder()
                                    .maxDrawDuration(0f)
                                    .chargeOnDraw(true)
                    );

                    // Include the default icon, this won't change in the hotbar when used but this works the best for now
                    customItemOptions.icon(itemLocation.toString());
                }

                if (item instanceof BlockItem blockItem) {
                    // Set the block_placer component to the correct block
                    // This fixes animations sometimes not showing
                    Block block = blockItem.getBlock();

                    customItemDefinition.component(
                            GeyserItemDataComponents.BLOCK_PLACER,
                            GeyserBlockPlacer.of(HydraulicKey.of(BuiltInRegistries.BLOCK.getKey(block)), !is2d)
                    );

                    CreativeMappings.setupBlock(block, customItemOptions);
                }

                // Spawn eggs can spawn multiple if this isnt set
                if (item instanceof SpawnEggItem) {
                    customItemDefinition.component(GeyserItemDataComponents.ENTITY_PLACER, Unit.INSTANCE);
                }

                // Put the song name onto a second line of the name like Bedrock does
                JukeboxPlayable playable = item.components().get(DataComponents.JUKEBOX_PLAYABLE);
                if (playable != null && playable.song().isBound()) {
                    customItemDefinition.displayName(item.components().getOrDefault(DataComponents.RARITY, Rarity.COMMON).color()
                            + Language.getInstance().getOrDefault(item.getDescriptionId())
                            + "\n§7" + playable.song().value().description().getString() + "§f");
                }

                customItemDefinition.bedrockOptions(customItemOptions);

                event.register(customItemDefinition.build());
            } catch (Exception e) {
                context.logger().error("Unable to register {}:", itemLocation, e);
            }
        }
    }
}

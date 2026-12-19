package org.geysermc.hydraulic.entity.geckolib;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.Identifier;
import org.geysermc.conduit.ConduitContext;
import org.geysermc.conduit.Conduits;
import org.geysermc.conduit.Summary;
import org.geysermc.conduit.Value;
import org.geysermc.conduit.VirtualMachine;
import org.geysermc.hydraulic.entity.animation.StateProperties;
import org.geysermc.hydraulic.entity.animation.Values;
import org.geysermc.hydraulic.entity.geckolib.GeckoLibEntity.Variants;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Finds the geometry, texture and animations a GeckoLib renderer draws its entity with.
 */
public final class GeckoLibScanner {
    private static final String GEO_ENTITY_RENDERER = "com/geckolib/renderer/GeoEntityRenderer";
    private static final String DEFAULT_ANIMATIONS = "com/geckolib/constant/DefaultAnimations";
    private static final String WITH_PREFIX = "withPrefix";
    private static final String WITH_PATH = "withPath";
    private static final String ADD_DATA = "addGeckolibData";
    private static final String GET_DATA = "getGeckolibData";
    private static final String GET_OR_DEFAULT_DATA = "getOrDefaultGeckolibData";
    // The render state a model's getters are given, which is also the entity once it has been rewritten
    private static final Value STATE = new Value.Parameter(0);

    /**
     * Reads a renderer as a GeckoLib one.
     *
     * @param vm the machine the renderer was captured by
     * @param context the context the renderer was read from
     * @param id the entity type the renderer draws
     * @param renderer the renderer, as constructed by its provider
     * @param logger the logger to report what could not be found to
     * @return the entity, or null if the renderer is not a GeckoLib one or its assets could not be found
     */
    @Nullable
    public static GeckoLibEntity scan(@NotNull VirtualMachine vm, @NotNull ConduitContext context, @NotNull Identifier id,
                                      @NotNull Value.Constructed renderer, @NotNull Logger logger) {
        Summary constructor = vm.summarize(renderer);
        Value model = constructor == null ? null : constructor.assignments().stream()
                .filter(assignment -> assignment.className().equals(GEO_ENTITY_RENDERER) && assignment.field().equals("model"))
                .map(Summary.Assignment::value)
                .findFirst().orElse(null);
        if (model == null) {
            return null;
        }

        Variants models = null;
        Variants textures = null;
        Identifier animations = null;
        if (model instanceof Value.Constructed constructed) {
            Summary fields = vm.summarize(constructed);
            Map<Value, Value> tickets = tickets(vm, constructed.className(), renderer.className());
            models = variants(vm, returned(vm, constructed.className(), "getModelResource"), fields, context, tickets);
            textures = variants(vm, returned(vm, constructed.className(), "getTextureResource"), fields, context, tickets);
            // Clips are numbered from one animation file, so a baby's own animations are left for the default ones
            Variants animation = variants(vm, returned(vm, constructed.className(), "getAnimationResource"), fields, context, Map.of());
            animations = animation == null ? null : Identifier.parse(animation.ids().getFirst());
        }

        // A renderer given only its entity type uses a DefaultedEntityGeoModel named after it.
        models = models == null ? new Variants(List.of(id.withPrefix("entity/").toString()), null) : models;
        textures = textures == null ? new Variants(List.of(id.withPath(path -> "textures/entity/" + path + ".png").toString()), null) : textures;
        animations = animations == null ? Identifier.parse(models.ids().getFirst()) : animations;

        List<String> found = new ArrayList<>();
        List<JsonObject> geometries = new ArrayList<>();
        for (String geometry : models.ids()) {
            JsonObject geo = read(context, Identifier.parse(geometry), "models/", ".geo.json");
            if (geo != null) {
                found.add(geometry);
                geometries.add(geo);
            }
        }

        if (geometries.isEmpty()) {
            logger.debug("Could not find the GeckoLib model {} that {} is drawn with", models.ids(), id);
            return null;
        }

        models = found.size() > 1 ? new Variants(found, models.selector()) : new Variants(found, null);

        JsonObject animation = read(context, animations, "animations/", ".animation.json");
        if (animation == null) {
            animation = new JsonObject();
            animation.add(GeckoLibEntity.ANIMATIONS, new JsonObject());
        }

        logger.debug("GeckoLib renderer for {}: models={} textures={} animations={}", id, models.ids(), textures.ids(), animations);
        return new GeckoLibEntity(id, geometries, models, textures, animation, heads(vm, renderer.className()));
    }

    @Nullable
    private static Value returned(@NotNull VirtualMachine vm, @NotNull String modelClass, @NotNull String getter) {
        Summary summary = vm.summarize(modelClass, getter, null);
        return summary == null ? null : summary.returned();
    }

    /**
     * Reads the GeckoLib data a model and renderer copy from the entity into its render state.
     */
    @NotNull
    private static Map<Value, Value> tickets(@NotNull VirtualMachine vm, @NotNull String modelClass, @NotNull String rendererClass) {
        Map<Value, Value> tickets = new HashMap<>();
        // Both take the entity first and the render state third
        for (Summary summary : new Summary[] { vm.summarize(modelClass, "addAdditionalStateData", null), vm.summarize(rendererClass, "addRenderData", null) }) {
            for (Summary.Invocation invocation : summary == null ? List.<Summary.Invocation>of() : summary.invocations()) {
                if (invocation.call() instanceof Value.InstanceCall(String _, String name, Value.Parameter(int state), List<Value> args)
                        && name.equals(ADD_DATA) && state == 2 && args.size() == 2) {
                    tickets.put(args.getFirst(), args.get(1));
                }
            }
        }

        return tickets;
    }

    /**
     * Reads the resources a getter picks between.
     *
     * @param returned what the getter returns
     * @param fields the model's constructor, for the fields it reads
     * @param context the context the model was read from
     * @param tickets the GeckoLib data the render state is given, by ticket
     * @return the resources, the shortest path first as variants are usually named by adding to the base name, or
     *         null if none could be read
     */
    @Nullable
    private static Variants variants(@NotNull VirtualMachine vm, @Nullable Value returned, @Nullable Summary fields, @NotNull ConduitContext context,
                                     @NotNull Map<Value, Value> tickets) {
        Set<String> ids = new LinkedHashSet<>();
        Value branches = returned == null ? null : branches(vm, returned, fields, context, ids);
        if (ids.isEmpty()) {
            return null;
        }

        List<String> sorted = ids.stream().sorted(Comparator.comparingInt(GeckoLibScanner::pathLength)).toList();
        Value selector = sorted.size() > 1 && branches != null ? fromEntity(branches, tickets) : null;
        return new Variants(selector == null ? sorted.subList(0, 1) : sorted, selector);
    }

    private static int pathLength(@NotNull String id) {
        return Identifier.parse(id).getPath().length();
    }

    /**
     * Collects the resources at the leaves of a getter's branches, and rewrites the leaves as their identifiers.
     *
     * @return the rewritten branches, or null if they can't be followed on the server
     */
    @Nullable
    private static Value branches(@NotNull VirtualMachine vm, @NotNull Value value, @Nullable Summary fields,
                                  @NotNull ConduitContext context, @NotNull Set<String> ids) {
        if (value instanceof Value.Conditional(Value condition, Value then, Value otherwise)) {
            Value left = branches(vm, then, fields, context, ids);
            Value right = branches(vm, otherwise, fields, context, ids);
            return left == null || right == null ? null : new Value.Conditional(condition, left, right);
        }

        if (value instanceof Value.Multiple(List<Value> values)) {
            values.forEach(inner -> branches(vm, inner, fields, context, ids));
            return null;
        }

        if (value instanceof Value.InstanceField(Value.This _, String _, String field) && fields != null) {
            Value assigned = fields.assigned(new Value.This(), field);
            if (assigned != null && !assigned.equals(value)) {
                return branches(vm, assigned, fields, context, ids);
            }
        }

        // Constants are usually held in static fields, which Conduit leaves unread
        if (value instanceof Value.Field(String owner, String field)) {
            Summary initializer = vm.summarize(owner, "<clinit>", null);
            Value assigned = initializer == null ? null : initializer.assigned(null, field);
            if (assigned != null) {
                return branches(vm, assigned, fields, context, ids);
            }
        }

        Identifier identifier = identifier(value, context);
        if (identifier == null) {
            return null;
        }

        ids.add(identifier.toString());
        return Value.literal(identifier.toString());
    }

    /**
     * Rewrites what a getter reads from the render state as what it is filled from on the entity, so the
     * server can work out which branch the client would take.
     *
     * @return the value computed from the entity, or null if something it reads isn't filled from the entity
     */
    @Nullable
    static Value fromEntity(@NotNull Value value, @NotNull Map<Value, Value> tickets) {
        boolean[] failed = {false};
        Value mapped = Values.map(value, node -> switch (node) {
            case Value.InstanceCall(String _, String name, Value state, List<Value> args)
                    when STATE.equals(state) && name.equals(GET_OR_DEFAULT_DATA) && args.size() == 2 -> tickets.getOrDefault(args.getFirst(), args.get(1));
            case Value.InstanceCall(String _, String name, Value state, List<Value> args)
                    when STATE.equals(state) && name.equals(GET_DATA) && args.size() == 1 && tickets.containsKey(args.getFirst()) -> tickets.get(args.getFirst());
            // The render state is always the type the model reads it as
            case Value.InstanceOf(Value inner, String _) when STATE.equals(inner) -> Value.literal(true);
            case Value.InstanceField(Value state, String _, String field) when STATE.equals(state) && StateProperties.vanilla(field) != null ->
                    StateProperties.vanilla(field);
            // Anything else read from the render state can't be computed on the server. What replaces a read is never
            // visited again, so the entity those replacements read, also the first parameter, isn't mistaken for it.
            case Value.InstanceCall(String _, String _, Value receiver, List<Value> args) when STATE.equals(receiver) || args.contains(STATE) -> fail(failed, node);
            case Value.InstanceField(Value receiver, String _, String _) when STATE.equals(receiver) -> fail(failed, node);
            case Value.StaticCall(String _, String _, List<Value> args) when args.contains(STATE) -> fail(failed, node);
            default -> node;
        });

        return failed[0] ? null : mapped;
    }

    @NotNull
    private static Value fail(boolean @NotNull [] failed, @NotNull Value node) {
        failed[0] = true;
        return node;
    }

    @Nullable
    private static Identifier identifier(@Nullable Value value, @NotNull ConduitContext context) {
        if (value instanceof Value.InstanceCall(String _, String name, Value base, List<Value> args)
                && args.size() == 1 && (name.equals(WITH_PREFIX) || name.equals(WITH_PATH))) {
            Identifier identifier = identifier(base, context);
            String part = string(args.getFirst(), context);
            if (identifier == null || part == null) {
                return null;
            }

            return name.equals(WITH_PREFIX) ? identifier.withPrefix(part) : identifier.withPath(part);
        }

        org.geysermc.hydraulic.entity.conduit.Identifier conduit = value == null ? null
                : Conduits.as(value, org.geysermc.hydraulic.entity.conduit.Identifier.class, context);
        return conduit == null || conduit.namespace() == null || conduit.path() == null ? null
                : Identifier.tryBuild(conduit.namespace(), conduit.path());
    }

    @Nullable
    private static String string(@NotNull Value value, @NotNull ConduitContext context) {
        return switch (value) {
            case Value.Literal(String text) -> text;
            case Value.Operation(Value.Operator operator, List<Value> parts) when operator == Value.Operator.CONCAT -> {
                StringBuilder joined = new StringBuilder();
                for (Value part : parts) {
                    String text = string(part, context);
                    if (text == null) {
                        yield null;
                    }
                    joined.append(text);
                }

                yield joined.toString();
            }

            case Value.InstanceCall(String _, String name, Value base, List<Value> args) when args.isEmpty() && name.equals("getPath") -> {
                Identifier identifier = identifier(base, context);
                yield identifier == null ? null : identifier.getPath();
            }
            default -> null;
        };
    }

    @NotNull
    private static List<String> heads(@NotNull VirtualMachine vm, @NotNull String rendererClass) {
        Summary summary = vm.summarize(rendererClass, "adjustModelBonesForRender", null);
        List<String> heads = new ArrayList<>();
        for (Summary.Invocation invocation : summary == null ? List.<Summary.Invocation>of() : summary.invocations()) {
            if (invocation.call() instanceof Value.InstanceCall(String _, String _, Value.InstanceCall(String _, String _, Value _, List<Value> lookup), List<Value> args)
                    && args.size() == 1 && args.getFirst() instanceof Value.Lambda lambda && DEFAULT_ANIMATIONS.equals(lambda.implOwner())
                    && lookup.size() == 1 && lookup.getFirst() instanceof Value.Literal(String bone) && !heads.contains(bone)) {
                heads.add(bone);
            }
        }

        return heads;
    }

    @Nullable
    private static JsonObject read(@NotNull ConduitContext context, @NotNull Identifier id, @NotNull String folder, @NotNull String extension) {
        String path = id.getPath();
        path = path.startsWith("geckolib/") ? path.substring("geckolib/".length()) : path;
        path = path.startsWith(folder) ? path.substring(folder.length()) : path;
        path = path.endsWith(extension) ? path.substring(0, path.length() - extension.length()) : path;

        try (InputStream stream = context.classLoader().getResourceAsStream("assets/" + id.getNamespace() + "/geckolib/" + folder + path + extension)) {
            return stream == null ? null : JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}

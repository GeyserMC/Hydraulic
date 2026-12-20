package org.geysermc.hydraulic.block;

import net.minecraft.core.Direction;
import org.jetbrains.annotations.NotNull;
import team.unnamed.creative.base.Axis3D;
import team.unnamed.creative.base.CubeFace;
import team.unnamed.creative.base.Vector3Float;
import team.unnamed.creative.model.Element;
import team.unnamed.creative.model.ElementFace;
import team.unnamed.creative.model.Model;
import team.unnamed.creative.texture.TextureUV;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Java models can leave out a face's UV (e.g. the vanilla wall and fence templates),
 * in which case it is worked out from the element bounds. Bedrock geometry has no
 * such default, so these faces need their UV set explicitly.
 */
public final class DefaultUvs {
    /**
     * Gets the default UV Java uses for a face of an element.
     *
     * @param face the face
     * @param from the element start, in model units
     * @param to the element end, in model units
     * @return the default UV, in the 0-1 range used by creative
     */
    @NotNull
    public static TextureUV defaultUv(@NotNull CubeFace face, @NotNull Vector3Float from, @NotNull Vector3Float to) {
        Vector3Float f = from.divide(16);
        Vector3Float t = to.divide(16);
        return switch (face) {
            case WEST -> TextureUV.uv(f.z(), 1 - t.y(), t.z(), 1 - f.y());
            case EAST -> TextureUV.uv(1 - t.z(), 1 - t.y(), 1 - f.z(), 1 - f.y());
            case DOWN -> TextureUV.uv(f.x(), 1 - t.z(), t.x(), 1 - f.z());
            case UP -> TextureUV.uv(f.x(), f.z(), t.x(), t.z());
            case NORTH -> TextureUV.uv(1 - t.x(), 1 - t.y(), 1 - f.x(), 1 - f.y());
            case SOUTH -> TextureUV.uv(f.x(), 1 - t.y(), t.x(), 1 - f.y());
        };
    }

    /**
     * Sets the default UV on every face of the model that doesn't have one.
     *
     * @param model the stitched model
     * @return the model with a UV on every face, or the same model if none were missing
     */
    @NotNull
    public static Model fill(@NotNull Model model) {
        if (!hasMissingUv(model) && !hasInvertedElement(model)) {
            return model;
        }

        List<Element> elements = new ArrayList<>(model.elements().size());
        for (Element element : model.elements()) {
            Map<CubeFace, ElementFace> faces = new EnumMap<>(CubeFace.class);
            for (Map.Entry<CubeFace, ElementFace> entry : element.faces().entrySet()) {
                CubeFace direction = entry.getKey();
                ElementFace face = entry.getValue();
                if (face.uv() == null) {
                    TextureUV uv = defaultUv(direction, element.from(), element.to());
                    face = ElementFace.face(uv, face.texture(), face.cullFace(), face.rotation(), face.tintIndex());
                }

                faces.put(direction, face);
            }

            addElement(elements, element, faces);
        }

        return model.toBuilder().elements(elements).build();
    }

    /**
     * Java accepts inverted elements where from > to, but Bedrock doesn't render cubes with a negative size.
     * Java draws north, west and down faces at from and the others at to, and mirroring a face along one of its
     * axes flips which way it faces, so an inverted element is split into one flat element per face.
     */
    private static void addElement(@NotNull List<Element> elements, @NotNull Element element, @NotNull Map<CubeFace, ElementFace> faces) {
        Vector3Float from = element.from();
        Vector3Float to = element.to();
        Vector3Float min = new Vector3Float(Math.min(from.x(), to.x()), Math.min(from.y(), to.y()), Math.min(from.z(), to.z()));
        if (min.equals(from)) {
            elements.add(element.toBuilder().faces(faces).build());
            return;
        }

        Vector3Float max = new Vector3Float(Math.max(from.x(), to.x()), Math.max(from.y(), to.y()), Math.max(from.z(), to.z()));
        boolean invertedParity = (from.x() > to.x()) ^ (from.y() > to.y()) ^ (from.z() > to.z());
        for (Map.Entry<CubeFace, ElementFace> entry : faces.entrySet()) {
            CubeFace face = entry.getKey();
            Axis3D axis = face.axis();
            float plane = (face.factor() < 0 ? from : to).get(axis);
            // Flipped when an odd number of the face's own two axes are inverted
            boolean flipped = invertedParity ^ (from.get(axis) > to.get(axis));
            CubeFace facing = flipped ? CubeFace.valueOf(Direction.valueOf(face.name()).getOpposite().name()) : face;
            elements.add(element.toBuilder().from(min.with(axis, plane)).to(max.with(axis, plane)).faces(Map.of(facing, entry.getValue())).build());
        }
    }

    private static boolean hasInvertedElement(@NotNull Model model) {
        for (Element element : model.elements()) {
            Vector3Float from = element.from();
            Vector3Float to = element.to();
            if (from.x() > to.x() || from.y() > to.y() || from.z() > to.z()) {
                return true;
            }
        }

        return false;
    }

    private static boolean hasMissingUv(@NotNull Model model) {
        for (Element element : model.elements()) {
            for (ElementFace face : element.faces().values()) {
                if (face.uv() == null) {
                    return true;
                }
            }
        }

        return false;
    }
}

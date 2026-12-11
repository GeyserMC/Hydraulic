package org.geysermc.hydraulic.block;

import net.kyori.adventure.key.Key;
import org.geysermc.pack.converter.type.model.ModelStitcher;
import org.jetbrains.annotations.NotNull;
import team.unnamed.creative.blockstate.Variant;
import team.unnamed.creative.model.Model;

import java.util.List;

public record ModelDefinition(
        @NotNull Model model,
        @NotNull List<Variant> variants
) {

    /**
     * Gets the first variant, which is the one used for geometry and rotation.
     *
     * @return the first variant
     */
    @NotNull
    public Variant variant() {
        return this.variants.getFirst();
    }

    /**
     * Gets the closest model in the parent chain that defines elements.
     *
     * @param provider the model provider
     * @return the model key
     */
    public Key elementsSource(@NotNull ModelStitcher.Provider provider) {
        Model current = model();
        while (current.elements().isEmpty() && current.parent() != null) {
            Model parent = provider.model(current.parent());
            if (parent == null) {
                break;
            }

            current = parent;
        }

        return current.key();
    }
}

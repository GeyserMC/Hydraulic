package org.geysermc.hydraulic.block;

import net.kyori.adventure.key.Key;
import org.geysermc.pack.converter.type.model.ModelStitcher;
import org.jetbrains.annotations.NotNull;
import team.unnamed.creative.blockstate.Variant;
import team.unnamed.creative.model.Model;

public record ModelDefinition(
        @NotNull Model model,
        @NotNull Variant variant
) {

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

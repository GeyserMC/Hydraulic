package org.geysermc.hydraulic.mixin.minecraft;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import net.minecraft.commands.ServerPlayerSuggestionContext;
import net.minecraft.commands.SuggestionBox;
import net.minecraft.commands.arguments.SerializableArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import org.geysermc.geyser.api.GeyserApi;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Sends modded argument types to Bedrock players as greedy strings, as Geyser fails the whole packet on an unknown type.
 */
@Mixin(SuggestionBox.class)
public class SuggestionBoxMixin {
    @ModifyExpressionValue(
            method = "fillUsableCommands",
            at = @At(value = "INVOKE", target = "Lcom/mojang/brigadier/tree/CommandNode;createBuilder()Lcom/mojang/brigadier/builder/ArgumentBuilder;")
    )
    @SuppressWarnings("unchecked")
    private static ArgumentBuilder<Object, ?> hydraulic$hideModdedArgument(ArgumentBuilder<Object, ?> builder, @Local(argsOnly = true) Object source) {
        if (!(builder instanceof RequiredArgumentBuilder<?, ?> required)) {
            return builder;
        }

        var argument = (RequiredArgumentBuilder<Object, ?>) required;
        if (hydraulic$isVanilla(argument)
                || !(source instanceof ServerPlayerSuggestionContext context) || !GeyserApi.api().isBedrockPlayer(context.entity().getUUID())) {
            return builder;
        }

        return RequiredArgumentBuilder.argument(argument.getName(), StringArgument.greedyString())
                .requires(argument.getRequirement())
                .forward(argument.getRedirect(), argument.getRedirectModifier(), argument.isFork())
                .executes(argument.getCommand())
                .suggests(argument.getSuggestionsProvider());
    }

    @Unique
    private static boolean hydraulic$isVanilla(RequiredArgumentBuilder<Object, ?> argument) {
        var key = BuiltInRegistries.COMMAND_ARGUMENT_TYPE.getKey(SerializableArgument.unwrapOrThrow(argument.getType()).type());
        return key != null && key.getNamespace().equals("minecraft");
    }
}

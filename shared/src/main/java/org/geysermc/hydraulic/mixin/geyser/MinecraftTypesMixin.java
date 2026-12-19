package org.geysermc.hydraulic.mixin.geyser;

import io.netty.buffer.ByteBuf;
import org.geysermc.hydraulic.sound.ModdedSounds;
import org.geysermc.mcprotocollib.protocol.codec.MinecraftTypes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.function.Function;
import java.util.function.IntFunction;

@Mixin(value = MinecraftTypes.class, remap = false)
public abstract class MinecraftTypesMixin {
    /**
     * Return null for modded block entity types instead of throwing
     */
    @Redirect(
        method = "readBlockEntityType",
        at = @At(value = "INVOKE", target = "Ljava/util/Objects;requireNonNull(Ljava/lang/Object;Ljava/lang/String;)Ljava/lang/Object;"),
        remap = false
    )
    private static Object allowUnknownBlockEntityType(Object type, String message) {
        return type;
    }

    // TODO: Temporary custom sound passthrough until we have a proper fix in place.
    @Redirect(
        method = "readSound(Lio/netty/buffer/ByteBuf;)Lorg/geysermc/mcprotocollib/protocol/data/game/level/sound/Sound;",
        at = @At(
            value = "INVOKE",
            target = ModdedSounds.READ_BY_ID
        )
    )
    private static Object hydraulic$readModdedSound(ByteBuf buf, IntFunction<Object> byId, Function<ByteBuf, Object> direct) {
        return ModdedSounds.read(buf, byId, direct);
    }
}

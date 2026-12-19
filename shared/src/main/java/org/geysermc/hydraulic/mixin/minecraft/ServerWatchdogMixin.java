package org.geysermc.hydraulic.mixin.minecraft;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.server.dedicated.ServerWatchdog;
import net.minecraft.util.Util;
import org.geysermc.hydraulic.pack.PackListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Stops the watchdog from killing the server while Hydraulic's pack conversion runs.
 * Only our own conversion is covered, so a hang caused by anything else still trips the watchdog.
 */
@Mixin(ServerWatchdog.class)
public class ServerWatchdogMixin {
    @ModifyExpressionValue(
            method = "run",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/server/dedicated/DedicatedServer;getNextTickTime()J")
    )
    private long hydraulic$ignoreConversion(long nextTickTime) {
        // Conversion runs in the server started hook, and vanilla resets nextTickTime straight after it
        return PackListener.isConverting() ? Util.getNanos() : nextTickTime;
    }
}

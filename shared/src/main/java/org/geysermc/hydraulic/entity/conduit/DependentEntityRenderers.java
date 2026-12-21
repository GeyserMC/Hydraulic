package org.geysermc.hydraulic.entity.conduit;

import org.geysermc.conduit.CaptureChannel;
import org.geysermc.conduit.Intercept;
import org.geysermc.conduit.Trace;
import org.geysermc.conduit.Value;

import java.util.function.Supplier;

// NeoForge's replacement for its removed renderer event; never called on Fabric
@Intercept("net.neoforged.neoforge.client.registries.DependentDeferredRegister$EntityRenderers")
public class DependentEntityRenderers {

    @Intercept.Capture
    public static CaptureChannel<EntityRendererRegistration> CAPTURE;

    public static void registerRenderer(Value register, Value type, Supplier<Trace> provider) {
        CAPTURE.emit(new EntityRendererRegistration(type, provider));
    }
}

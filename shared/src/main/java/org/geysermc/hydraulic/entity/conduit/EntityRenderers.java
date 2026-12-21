package org.geysermc.hydraulic.entity.conduit;

import org.geysermc.conduit.CaptureChannel;
import org.geysermc.conduit.Intercept;
import org.geysermc.conduit.Trace;
import org.geysermc.conduit.Value;

import java.util.function.Supplier;

// Since 26.4 every platform registers entity renderers through vanilla's registry
@Intercept("net.minecraft.client.renderer.entity.EntityRenderers")
public class EntityRenderers {

    @Intercept.Capture
    public static CaptureChannel<EntityRendererRegistration> CAPTURE;

    public static void register(Value registry, Value type, Supplier<Trace> provider) {
        CAPTURE.emit(new EntityRendererRegistration(type, provider));
    }
}

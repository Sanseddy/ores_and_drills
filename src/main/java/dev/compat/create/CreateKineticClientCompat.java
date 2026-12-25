package dev.compat.create;

import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** Client-only registration for the optional Create kinetic port renderer. */
public final class CreateKineticClientCompat {
    private CreateKineticClientCompat() {}

    public static void registerRenderer(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(
                CreateKineticCompat.PORT_BE.get(), CustomDrillKineticPortRenderer::new);
    }
}

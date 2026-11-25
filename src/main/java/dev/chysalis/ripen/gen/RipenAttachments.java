package dev.chysalis.ripen.gen;

import dev.chysalis.ripen.Ripen;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.List;

/**
 * Structure guard boxes of a chunk, written after its features (when structure starts are reachable)
 * and read and removed when the chunk ripens. Persistent only so a chunk saved in between keeps them;
 * finished chunks carry nothing.
 */
public final class RipenAttachments {
    public static final AttachmentType<List<BoundingBox>> GUARDS = AttachmentRegistry.create(Ripen.id("guards"),
            builder -> builder.persistent(BoundingBox.CODEC.listOf()));

    private RipenAttachments() {}

    public static void init() {
        // class load registers the attachment
    }
}

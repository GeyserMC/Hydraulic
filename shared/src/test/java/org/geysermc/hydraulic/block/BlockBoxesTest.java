package org.geysermc.hydraulic.block;

import net.kyori.adventure.key.Key;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.geysermc.geyser.api.block.custom.component.BoxComponent;
import org.geysermc.hydraulic.util.GeoUtil;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlockBoxesTest {
    private static final BoxComponent FULL = new BoxComponent(-8, 0, -8, 16, 16, 16);

    @Test
    void stairsKeepTheirStepForCollision() {
        VoxelShape stairs = Shapes.or(Shapes.box(0, 0, 0, 1, 0.5, 1), Shapes.box(0, 0.5, 0.5, 1, 1, 1));

        List<BoxComponent> collision = BlockPackModule.createCollisionBoxes(stairs, 0, 0);
        assertTrue(collision.size() > 1, "stairs collapsed into one box: " + collision);
        assertTrue(collision.stream().noneMatch(FULL::equals), "stairs collide as a full block: " + collision);

        // Bedrock has a single selection box, so it covers the whole shape
        assertEquals(FULL, BlockPackModule.createSelectionBox(stairs, 0, 0));
    }

    @Test
    void emptyShapeHasNoCollision() {
        assertEquals(List.of(BoxComponent.emptyBox()), BlockPackModule.createCollisionBoxes(Shapes.empty(), 0, 0));
    }

    @Test
    void modelsInSubfoldersGetDistinctNames() {
        assertEquals("geometry.mod.oak.leaves", GeoUtil.modelGeometry(Key.key("mod", "block/oak/leaves")));
        assertEquals("geometry.mod.leaves", GeoUtil.modelGeometry(Key.key("mod", "block/leaves")));
        assertEquals("geometry.stone", GeoUtil.modelGeometry(Key.key("minecraft", "block/stone")));
    }
}

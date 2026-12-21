package org.geysermc.hydraulic.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.TrappedChestBlock;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InteractableBlocksTest {
    @Test
    void blocksOverridingUseAreInteractable() {
        assertTrue(InteractableBlocks.isInteractable(ChestBlock.class));
        assertTrue(InteractableBlocks.isInteractable(CakeBlock.class));
    }

    @Test
    void useInheritedFromASuperclassCounts() {
        assertTrue(InteractableBlocks.isInteractable(TrappedChestBlock.class));
    }

    @Test
    void plainBlocksAreNotInteractable() {
        assertFalse(InteractableBlocks.isInteractable(Block.class));
    }
}

package io.github.immakingtools.sereneseasonsmultifix;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
/** Client-only visual-hide decision (renders, outline). */
public final class VisualRules {

    private VisualRules() {}

    public static boolean hidesLeaf(BlockState state) {
        return ClientEvents.hidesLeaves() && LeafRules.isDeciduousLeaf(state);
    }

    public static boolean shouldHideClient(net.minecraft.world.level.BlockAndTintGetter level, BlockPos pos, BlockState state) {
        if (!ClientEvents.hidesLeaves() || state.is(LeafRules.NEVER_HIDE)) return false;
        if (LeafRules.isDeciduousLeaf(state)) return true;
        return LeafRules.canHideAboveLeaf(state) && LeafRules.isDeciduousLeaf(level.getBlockState(pos.below()));
    }
}

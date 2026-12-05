package io.github.immakingtools.sereneseasonsmultifix;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

import snownee.snow.Hooks;
import snownee.snow.block.SnowVariant;

/**
 * Snow Real Magic integration (class only loads when SRM is present).
 * Mirrors Immersive Snow Reloaded's SnowRealMagicHook.
 */
public final class SrmBridge {

    public static boolean canContain(BlockState state) {
        return Hooks.canContainState(state);
    }

    public static boolean replaceBlock(ServerLevel level, BlockPos pos, BlockState state) {
        return Hooks.convert(level, pos, state, 1, 2, true) && level.getBlockState(pos) != state;
    }

    public static boolean canMelt(BlockState state) {
        return state.getBlock() instanceof SnowVariant;
    }

    public static boolean melt(ServerLevel level, BlockPos pos, BlockState state) {
        BlockState raw = ((SnowVariant) state.getBlock()).srm$getRaw(state, level, pos);
        return level.setBlock(pos, raw, 3, 1);
    }

    private SrmBridge() {}
}

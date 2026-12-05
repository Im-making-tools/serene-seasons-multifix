package io.github.immakingtools.sereneseasonsmultifix;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * Shared (server + client) leaf classification and "hidden world block" rules.
 *
 * Deciduous = anything in #minecraft:leaves minus conifer/never-hide tags.
 * DynamicTrees/DTPlus place vanilla leaf blocks, so they are covered automatically.
 */
public final class LeafRules {

    public static final TagKey<Block> DECIDUOUS = tag("deciduous_leaves");
    public static final TagKey<Block> CONIFER = tag("conifer_leaves");
    public static final TagKey<Block> ALWAYS_HIDE = tag("always_hide_on_leafless_season");
    public static final TagKey<Block> NEVER_HIDE = tag("never_hide_on_leafless_season");
    public static final TagKey<Block> HIDE_WITH = tag("hide_with_hidden_leaves");
    public static final TagKey<Block> SNOW_BLACKLIST = tag("snow_placement_blacklist");

    private LeafRules() {}

    private static TagKey<Block> tag(String name) {
        return TagKey.create(Registries.BLOCK, SSMultifixMod.id(name));
    }

    public static boolean isDeciduousLeaf(BlockState state) {
        if (state.is(CONIFER) || state.is(NEVER_HIDE)) return false;
        if (state.is(DECIDUOUS) || state.is(ALWAYS_HIDE)) return true;
        return state.is(BlockTags.LEAVES) && !isPersistent(state);
    }

    private static boolean isPersistent(BlockState state) {
        return state.hasProperty(BlockStateProperties.PERSISTENT)
                && state.getValue(BlockStateProperties.PERSISTENT);
    }

    /** A deciduous leaf currently hidden by the season. */
    public static boolean hiddenLeaf(BlockState state) {
        return LeaflessState.leafless && state != null && isDeciduousLeaf(state);
    }

    /** Blocks that visually attach to the block below (hidden together with hidden leaves). */
    public static boolean isAttachable(BlockState state) {
        return state.is(BlockTags.FENCES) || state.is(BlockTags.FENCE_GATES) || state.is(BlockTags.WALLS)
                || state.is(BlockTags.SLABS) || state.is(BlockTags.STAIRS) || state.is(BlockTags.WOOL_CARPETS)
                || state.is(BlockTags.PRESSURE_PLATES);
    }

    static boolean canHideAboveLeaf(BlockState state) {
        if (state.isAir()) return false;
        if (state.is(Blocks.SNOW) && ModConf.S_HIDE_SNOW_ABOVE_HIDDEN.get()) return true;
        return ModConf.S_HIDE_ATTACHED_TO_HIDDEN.get() && (state.is(HIDE_WITH) || isAttachable(state));
    }

    /**
     * Server-rule flavor of the hidden test: hidden leaf, or snow/attached block on top
     * of a hidden leaf, gated by the COMMON config. Used for collision + light rules.
     * {@code level} may be any BlockGetter (including null for cached paths - callers
     * always have one).
     */
    public static boolean hiddenWorldBlock(BlockGetter level, BlockPos pos, BlockState state) {
        if (!LeaflessState.leafless || !ModConf.S_ENABLED.get() || state.isAir() || state.is(NEVER_HIDE)) return false;
        if (isDeciduousLeaf(state)) return true;
        if (level == null || !canHideAboveLeaf(state)) return false;
        // MUST NOT force-load chunks here: this runs inside the threaded light
        // engine (getLightBlock), where a blocking getChunk() join deadlocks the
        // worker pool against the chunk main thread.
        BlockState below;
        if (level instanceof net.minecraft.server.level.ServerLevel serverLevel) {
            BlockPos belowPos = pos.below();
            var chunk = serverLevel.getChunkSource().getChunkNow(belowPos.getX() >> 4, belowPos.getZ() >> 4);
            if (chunk == null) return false;
            below = chunk.getBlockState(belowPos);
        } else if (level instanceof net.minecraft.world.level.LevelReader reader) {
            BlockPos belowPos = pos.below();
            if (!reader.hasChunkAt(belowPos)) return false;
            below = reader.getBlockState(belowPos);
        } else {
            // DH / dhturbo proxy levels (structure prefetch) throw from getChunkSource;
            // treat as "cannot decide" = no extra hiding instead of blowing up their pass.
            try {
                below = level.getBlockState(pos.below());
            } catch (UnsupportedOperationException e) {
                return false;
            }
        }
        return isDeciduousLeaf(below);
    }

    public static boolean passThrough(BlockGetter level, BlockPos pos, BlockState state) {
        return ModConf.S_PASS_THROUGH_HIDDEN.get() && hiddenWorldBlock(level, pos, state);
    }

    public static boolean lightBlockingRemoved(BlockGetter level, BlockPos pos, BlockState state) {
        return ModConf.S_REMOVE_LIGHT_BLOCKING.get() && hiddenWorldBlock(level, pos, state);
    }
}

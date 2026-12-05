package io.github.immakingtools.sereneseasonsmultifix;

import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.TranslatableEnum;

import java.util.List;

public final class ModConf {

    public static final ModConfigSpec clientSpec;
    public static final ModConfigSpec serverSpec;

    // CLIENT
    static final ModConfigSpec.BooleanValue C_ENABLED;
    static final ModConfigSpec.BooleanValue C_REMOVE_BLOCK_OUTLINE;
    static final ModConfigSpec.BooleanValue C_LOD_ON_SEASON_CHANGE;
    static final ModConfigSpec.EnumValue<SurfaceDetail> C_LOD_SURFACE_DETAIL;
    static final ModConfigSpec.IntValue C_LOD_RELOAD_PER_TICK;

    enum SurfaceDetail implements TranslatableEnum {
        APPROXIMATE, DETAILED;

        @Override
        public Component getTranslatedName() {
            return Component.translatable(this == APPROXIMATE
                    ? "serenesessionsmultifix.configuration.surface_detail.approximate"
                    : "serenesessionsmultifix.configuration.surface_detail.detailed");
        }
    }

    // COMMON (server-authoritative; NeoForge syncs COMMON configs to clients)
    static final ModConfigSpec.BooleanValue S_ENABLED;
    static final ModConfigSpec.ConfigValue<List<? extends String>> S_LEAF_DROP_SUBSEASONS;
    static final ModConfigSpec.BooleanValue S_PASS_THROUGH_HIDDEN;
    static final ModConfigSpec.BooleanValue S_REMOVE_LIGHT_BLOCKING;
    static final ModConfigSpec.BooleanValue S_HIDE_SNOW_ABOVE_HIDDEN;
    static final ModConfigSpec.BooleanValue S_HIDE_ATTACHED_TO_HIDDEN;
    static final ModConfigSpec.BooleanValue S_FORCE_RELIGHT;
    static final ModConfigSpec.BooleanValue S_SEASON_MESSAGES;
    static final ModConfigSpec.BooleanValue S_CHUNK_REFRESH;
    static final ModConfigSpec.IntValue S_REFRESH_RADIUS;
    static final ModConfigSpec.IntValue S_REFRESH_CHUNKS_PER_TICK;
    public static final ModConfigSpec.BooleanValue S_TAKEOVER_ISR;
    static final ModConfigSpec.BooleanValue S_LOD_ON_SNOW_CHANGE;
    static final ModConfigSpec.IntValue S_DRIFT_PER_TICK;

    static {
        ModConfigSpec.Builder cb = new ModConfigSpec.Builder();
        cb.comment("Visual leaf-hiding on the client.").push("leaves");
        C_ENABLED = cb.comment("Hide deciduous leaves in late autumn and winter by default. Updates loaded terrain and Distant Horizons without a restart. Visual only; server collision and lighting rules are separate.")
                .translation("serenesessionsmultifix.configuration.leaves.enabled")
                .define("enabled", true);
        C_REMOVE_BLOCK_OUTLINE = cb.comment("Do not draw the selection outline of hidden blocks.")
                .define("remove_block_outline", true);
        cb.pop();
        cb.comment("Distant Horizons LOD refresh on the client.").push("distant_horizons");
        C_LOD_ON_SEASON_CHANGE = cb.comment("Refresh seasonal colours, snow and ice on visible Distant Horizons sections. Leaf visibility is refreshed independently.")
                .define("refresh_on_season_change", true);
        C_LOD_SURFACE_DETAIL = cb.comment("Approximate uses the fast seasonal surface preview. Detailed also checks snow support, light, and the shores of cold water. Changes visible LODs without regenerating terrain.")
                .defineEnum("surface_detail", SurfaceDetail.APPROXIMATE);
        C_LOD_RELOAD_PER_TICK = cb.comment("Maximum visible DH mesh rebuilds started per update during a season flip.")
                .defineInRange("reload_per_tick", 16, 1, 32);
        cb.pop();
        clientSpec = cb.build();

        ModConfigSpec.Builder sb = new ModConfigSpec.Builder();
        sb.comment("Server-side season world rules.").push("season_rules");
        S_ENABLED = sb.comment("Master switch for leaf season rules (collision/light/snow/relight).")
                .translation("serenesessionsmultifix.configuration.season_rules.enabled")
                .define("enabled", true);
        S_LEAF_DROP_SUBSEASONS = sb.comment("Sub-seasons during which deciduous leaves are hidden.",
                        "Valid: early_spring, mid_spring, late_spring, early_summer, mid_summer, late_summer,",
                        "early_autumn, mid_autumn, late_autumn, early_winter, mid_winter, late_winter.")
                .defineListAllowEmpty("leaf_drop_subseasons",
                        List.of("late_autumn", "early_winter", "mid_winter", "late_winter"),
                        o -> o instanceof String s && !s.isBlank());
        S_PASS_THROUGH_HIDDEN = sb.comment("Players and entities pass through leaves hidden by the season.")
                .define("pass_through_hidden_blocks", true);
        S_REMOVE_LIGHT_BLOCKING = sb.comment("Hidden blocks no longer attenuate light.")
                .define("remove_light_blocking", true);
        S_HIDE_SNOW_ABOVE_HIDDEN = sb.comment("Snow layers sitting on hidden leaves are hidden as well.")
                .define("hide_snow_above_hidden_leaves", true);
        S_HIDE_ATTACHED_TO_HIDDEN = sb.comment("Fences, walls, slabs, stairs, carpets and plates attached to hidden leaves are hidden as well.")
                .define("hide_blocks_attached_to_hidden_leaves", true);
        S_FORCE_RELIGHT = sb.comment("Force a light re-scan around players when the season flips (expensive, spread over ticks).")
                .define("force_relight_on_season_change", true);
        S_SEASON_MESSAGES = sb.comment("Send an in-game message when leaves fall or regrow.")
                .define("season_messages", true);
        sb.pop();
        sb.comment("Season-aware chunk recalculation.").push("chunk_refresh");
        S_CHUNK_REFRESH = sb.comment("Recalculate snow/ice when chunks load and when the season changes.")
                .translation("serenesessionsmultifix.configuration.chunk_refresh.enabled")
                .define("enabled", true);
        S_REFRESH_RADIUS = sb.comment("Chunk radius around each player swept on season change.")
                .defineInRange("season_sweep_radius_chunks", 32, 4, 128);
        S_REFRESH_CHUNKS_PER_TICK = sb.comment("Chunks processed per server tick (both load queue and season sweep).")
                .defineInRange("chunks_per_tick", 8, 1, 64);
        S_LOD_ON_SNOW_CHANGE = sb.comment("Notify Distant Horizons when a chunk's snow coverage changes.")
                .define("refresh_lods_on_snow_change", true);
        S_TAKEOVER_ISR = sb.comment("With Immersive Snow Reloaded installed: cancel its own chunk-processing tick "
                        + "(its neighbour guard lets it setBlock against not-yet-generated chunks, which blocks the "
                        + "server thread in ServerChunkCache.getChunk and deadlocks integrated servers) "
                        + "and run this mod's FULL-3x3-guarded port instead. Set false to let ISR process chunks itself.")
                .define("takeover_isr_chunk_processing", true);
        S_DRIFT_PER_TICK = sb.comment("Resident chunks rechecked per server tick with any spare reconciliation budget.",
                        "Repairs changes such as growing or decaying Dynamic Trees. 0 disables.")
                .defineInRange("drift_check_chunks_per_tick", 1, 0, 16);
        sb.pop();
        serverSpec = sb.build();
    }

    private ModConf() {}
}

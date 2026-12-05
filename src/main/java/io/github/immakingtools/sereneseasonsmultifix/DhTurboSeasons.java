package io.github.immakingtools.sereneseasonsmultifix;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;

import net.neoforged.neoforge.server.ServerLifecycleHooks;

import sereneseasons.api.season.Season;
import sereneseasons.init.ModConfig;
import sereneseasons.init.ModTags;
import sereneseasons.season.SeasonHooks;

/** Shared seasonal temperature rules for Turbo generation and cached LOD projection. */
public final class DhTurboSeasons {
    private DhTurboSeasons() {}

    public static boolean coldHere(Holder<Biome> biome, BlockPos pos, boolean water) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        ServerLevel level = server == null ? null : server.overworld();
        return biome.value().hasPrecipitation() && (level == null ? biome.value().coldEnoughToSnow(pos)
                : SeasonHooks.getBiomeTemperature(level, biome, pos) < 0.15F);
    }

    static boolean coldInSeason(Season.SubSeason season, Holder<Biome> biome, BlockPos pos, boolean underTree) {
        return biome.value().hasPrecipitation() && belowFreezing(season, biome, pos);
    }

    static boolean belowFreezing(Season.SubSeason season, Holder<Biome> biome, BlockPos pos) {
        return season == null ? biome.value().coldEnoughToSnow(pos)
                : SeasonHooks.getBiomeTemperatureInSeason(season, biome, pos) < 0.15F;
    }

    static boolean waterBelowFreezing(Season.SubSeason season, Holder<Biome> biome, BlockPos pos, boolean detailed) {
        // Serene Seasons excludes the regular river along with oceans. Detailed can
        // resolve a river's banks, so let its water (not its biome's land) cool seasonally.
        if (detailed && season != null && biome.is(Biomes.RIVER)
                && biome.is(ModTags.Biomes.BLACKLISTED_BIOMES) && !biome.is(ModTags.Biomes.TROPICAL_BIOMES)) {
            float localTemperature = SeasonHooks.getBiomeTemperatureInSeason(season, biome, pos);
            return localTemperature + ModConfig.seasons.getSeasonProperties(season).biomeTempAdjustment() < 0.15F;
        }
        return belowFreezing(season, biome, pos);
    }

    /** Optional biome policy extension: -1 uses the normal temperature, shore and provenance rules. */
    static int iceCalendar(Season.SubSeason season, Holder<Biome> biome) { return -1; }

    /** Private editor policies are queried only while rendering a captured draft. */
    static int editorSnow(Object editorDraft, Holder<Biome> biome, boolean underTree, BlockPos pos) { return -1; }
    static int editorIce(Object editorDraft, Holder<Biome> biome) { return -1; }
}

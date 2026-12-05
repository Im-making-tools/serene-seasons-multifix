package io.github.immakingtools.sereneseasonsmultifix;

import bl4ckscor3.mod.snowundertrees.SnowUnderTrees;
import com.seibel.distanthorizons.api.enums.worldGeneration.EDhApiWorldGenerationStep;
import com.seibel.distanthorizons.common.wrappers.block.BlockStateWrapper_neoforge;
import com.seibel.distanthorizons.core.dataObjects.BlockBiomeWrapperPair;
import com.seibel.distanthorizons.core.dataObjects.fullData.sources.FullDataSourceV2;
import com.seibel.distanthorizons.core.dependencyInjection.SingletonInjector;
import com.seibel.distanthorizons.core.pos.DhSectionPos;
import com.seibel.distanthorizons.core.util.FullDataPointUtil;
import com.seibel.distanthorizons.core.wrapperInterfaces.IWrapperFactory;
import com.seibel.distanthorizons.core.wrapperInterfaces.block.IBlockStateWrapper;
import com.seibel.distanthorizons.core.wrapperInterfaces.world.IBiomeWrapper;
import com.seibel.distanthorizons.core.wrapperInterfaces.world.IClientLevelWrapper;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.fml.ModList;

import java.util.Arrays;
import java.util.concurrent.ConcurrentHashMap;

/** DH walks columns top-down. State is local to one render worker and one tile conversion. */
public final class LodColumnSeason {
    private boolean buildingMesh;
    private boolean invalidMesh;
    private LodRefresh.View meshView;
    private ConcurrentHashMap<BlockBiomeWrapperPair, Integer> previewColors;
    private long meshPos;
    private boolean centerTile;
    private boolean edgeOnly;
    private int edgeX, edgeZ;
    private boolean hasSnowTops;
    private final short[] snowTops = new short[64 * 64];
    private static final ThreadLocal<LodColumnSeason> COLUMNS = new ThreadLocal<>();
    private static final boolean SRM_LOADED = ModList.get().isLoaded("snowrealmagic");
    private static final byte OPEN = 1, COVER = 2, DECIDUOUS = 3, TERRAIN = 4, ROOF = 5, WATER = 6,
            ICE = 7, SNOW = 8, LEAVES = 9, VEGETATION = 10;
    private static final TagKey<Block> DT_LEAVES = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath("dynamictrees", "leaves"));
    private static final TagKey<Block> DT_BRANCHES = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath("dynamictrees", "branches"));
    // One role per DH palette ID for this tile, not per block. A role alone doesn't imply sky exposure.
    private byte[] surfaceKinds = new byte[0];
    private int paletteSize;
    private final LongArrayList editedColumn = new LongArrayList();
    private IBlockStateWrapper air;
    private IBlockStateWrapper water;
    private IBlockStateWrapper ice;
    private IBiomeWrapper lastBiome;
    private Holder<Biome> lastClimate;
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private LodRefresh.View view;
    private int minY;
    private int replacedRun;
    private IBlockStateWrapper replacement;
    private int iceCapRun;
    private int clearedSnowRun;
    private int crownSkinRun;
    private int snowPlantFrom;
    private int snowPlantTo;

    private LodColumnSeason() {}

    public static LodColumnSeason current() {
        LodColumnSeason column = COLUMNS.get();
        if (column == null) COLUMNS.set(column = new LodColumnSeason());
        return column;
    }

    public static Object editorDraft() {
        LodColumnSeason column = COLUMNS.get();
        return column == null || column.meshView == null ? null : column.meshView.editorDraft();
    }

    public static ConcurrentHashMap<BlockBiomeWrapperPair, Integer> tintCache(ConcurrentHashMap<BlockBiomeWrapperPair, Integer> live) {
        LodColumnSeason column = COLUMNS.get();
        if (column == null || column.meshView == null || column.meshView.editorDraft() == null) return live;
        // DH keys the shared map by block and biome only, with no preview identity.
        if (column.previewColors == null) column.previewColors = new ConcurrentHashMap<>();
        return column.previewColors;
    }

    public void beginMesh(LodRefresh.View season, long section) {
        buildingMesh = true;
        invalidMesh = false;
        meshView = season;
        meshPos = section;
        hasSnowTops = false;
        if (season != null && (season.previewSnow() || season.snowUnderTrees())) Arrays.fill(snowTops, (short) 0);
    }

    public void invalidPalette() {
        if (centerTile) invalidMesh = true;
    }

    public boolean invalidMesh() {
        return invalidMesh;
    }

    public void endMesh() {
        if (meshView != null && meshView.editorDraft() != null && previewColors != null) previewColors.clear();
        meshView = null;
        buildingMesh = false;
        hasSnowTops = false;
    }

    public void beginTile(FullDataSourceV2 source, IClientLevelWrapper level) {
        view = buildingMesh ? meshView : LodRefresh.liveViewFor(level);
        minY = level.getMinHeight();
        centerTile = buildingMesh && source.getPos() == meshPos;
        edgeOnly = buildingMesh && !centerTile && view != null && view.detailed();
        if (edgeOnly) {
            // Detailed meshes load the full adjacent DTO for provenance and shore samples.
            // DH's face builder still needs just the one column-wide edge facing the center.
            long tile = source.getPos();
            int dx = Integer.compare(DhSectionPos.getX(meshPos), DhSectionPos.getX(tile));
            int dz = Integer.compare(DhSectionPos.getZ(meshPos), DhSectionPos.getZ(tile));
            int last = 63 << source.getDataDetailLevel();
            edgeX = dx == 0 ? Integer.MIN_VALUE : DhSectionPos.getMinCornerBlockX(tile) + (dx > 0 ? last : 0);
            edgeZ = dz == 0 ? Integer.MIN_VALUE : DhSectionPos.getMinCornerBlockZ(tile) + (dz > 0 ? last : 0);
        }
        if (view != null && (view.previewSnow() || view.snowUnderTrees() || view.hideLeaves())) {
            paletteSize = source.mapping.getMaxValidId() + 1;
            if (surfaceKinds.length < paletteSize) {
                surfaceKinds = new byte[Math.max(paletteSize, Math.max(64, surfaceKinds.length * 2))];
            } else {
                Arrays.fill(surfaceKinds, 0, paletteSize, (byte) 0);
            }
        }
    }

    public void endTile() {
        view = null;
        air = null;
        water = null;
        ice = null;
        lastBiome = null;
        lastClimate = null;
        replacement = null;
    }

    private Holder<Biome> climate(IBiomeWrapper biome) {
        if (biome == lastBiome) return lastClimate;
        lastBiome = biome;
        lastClimate = null;
        if (biome != null && biome.getWrappedMcObject() instanceof Holder<?> holder && holder.value() instanceof Biome value) {
            @SuppressWarnings("unchecked") Holder<Biome> supplied = (Holder<Biome>) holder;
            // DH 3.3 deserializes a stored biome as Holder.Direct. It has no key or tags, so
            // neither a per-biome calendar nor an ocean exclusion can match it as supplied.
            if (supplied.kind() == Holder.Kind.REFERENCE) lastClimate = supplied;
            else {
                var registry = view.level().registryAccess().registryOrThrow(Registries.BIOME);
                var key = ResourceLocation.tryParse(biome.getSerialString());
                lastClimate = key == null ? registry.wrapAsHolder(value)
                        : registry.getHolder(key).<Holder<Biome>>map(h -> h).orElse(supplied);
            }
        }
        return lastClimate;
    }

    public LongArrayList prepareColumn(LongArrayList column, IClientLevelWrapper level, FullDataSourceV2 source, int x, int z) {
        replacedRun = iceCapRun = clearedSnowRun = crownSkinRun = -1;
        snowPlantFrom = snowPlantTo = -1;
        if (edgeOnly && x != edgeX && z != edgeZ) return null;
        if (view == null || column == null || (!view.previewSnow() && !view.snowUnderTrees())) return column;
        boolean detailed = view.detailed();
        if (view.previewSnow() && source.getDataDetailLevel() > 0) column = flattenBuriedSnowSkins(column, source);

        // Runs are top-down. Use the first visible surface after dropping deciduous leaves
        // or stale snow; a buried water or roof run must never get a seasonal cap.
        int skyAbove = 0;
        boolean canopy = false;
        boolean canPlace = false;
        boolean retainedSnowSkin = false;
        boolean hiddenCrown = true;
        int previousBottom = Integer.MAX_VALUE;
        for (int run = 0; run < column.size(); run++) {
            long packed = column.getLong(run);
            int id = FullDataPointUtil.getId(packed);
            if (id >= paletteSize) break; // Leave malformed palettes to DH's normal diagnostic path.
            byte kind = surfaceKinds[id];
            if (kind == 0) kind = surfaceKind(source.mapping.getBlockStateWrapper(id), id);
            int sky = FullDataPointUtil.getSkyLight(packed);
            int runBottom = FullDataPointUtil.getBottomY(packed);
            if (canopy && runBottom + FullDataPointUtil.getHeight(packed) < previousBottom) canPlace = true;
            previousBottom = runBottom;
            // Turbo and native extraction can leave one observed snow skin on the leaves. It is
            // not evidence of snow on the floor, especially when winter hides the crown.
            if (!canopy && kind == SNOW && FullDataPointUtil.getHeight(packed) == 1) {
                var support = supportBelow(source, column, run);
                if (support != null && support.getWrappedMcObject() instanceof BlockState state
                        && (state.is(BlockTags.LEAVES) || state.is(DT_LEAVES))) {
                    crownSkinRun = run;
                    skyAbove = Math.max(skyAbove, sky);
                    continue;
                }
            }
            if ((kind == DECIDUOUS || kind == LEAVES)
                    && (canopy || Math.max(sky, skyAbove) >= 14)
                    && source.mapping.getBlockStateWrapper(id).getWrappedMcObject() instanceof BlockState leaf
                    && (leaf.is(BlockTags.LEAVES) || leaf.is(DT_LEAVES)) && !leaf.is(LeafRules.SNOW_BLACKLIST)) {
                hiddenCrown &= kind == DECIDUOUS && view.hideLeaves();
                canopy = true;
                canPlace = false;
                continue;
            }
            if (canopy) {
                IBlockStateWrapper block = source.mapping.getBlockStateWrapper(id);
                if (block == null) break;
                if (block.isAir()) {
                    canPlace = true;
                    continue;
                }
                if (!(block.getWrappedMcObject() instanceof BlockState state) || state.is(LeafRules.SNOW_BLACKLIST)) break;
                if (state.is(DT_BRANCHES)) {
                    canPlace = false;
                    continue;
                }
                if (kind == VEGETATION) {
                    canPlace = true;
                    continue;
                }
                if (kind != SNOW && (kind != TERRAIN && kind != ROOF && kind != WATER && kind != ICE || !canPlace)) break;
            } else if (!view.previewSnow() && kind != OPEN && kind != VEGETATION) break;
            if (kind == OPEN || kind == VEGETATION || (kind == DECIDUOUS && view.hideLeaves())) {
                skyAbove = Math.max(skyAbove, sky);
                continue;
            }
            if (kind == COVER || kind == LEAVES || kind == DECIDUOUS || (!canopy && Math.max(sky, skyAbove) < 14)) break;

            Holder<Biome> climate = climate(source.mapping.getBiomeWrapper(id));
            if (climate == null) break;
            int light = FullDataPointUtil.getBlockLight(packed);
            int height = FullDataPointUtil.getHeight(packed);
            int top = minY + FullDataPointUtil.getBottomY(packed) + height;
            pos.set(x, top, z);
            var skinSupport = kind == SNOW && height == 1 ? supportBelow(source, column, run) : null;
            BlockState skinBed = skinSupport != null && skinSupport.getWrappedMcObject() instanceof BlockState b ? b : null;
            boolean wetSurface = kind == WATER || kind == ICE || skinBed != null && (skinBed.is(Blocks.WATER) || skinBed.is(Blocks.ICE));
            int iceRule = wetSurface ? iceCalendar(climate) : -1;
            boolean canopySnow = canopy && !wetSurface && view.snowUnderTrees();
            if (canopySnow && SnowUnderTrees.isBiomeDisabled(climate)) break;
            // With SUT disabled let Multifix see through only leaves it actually hides. Its ordinary
            // seasonal preview still applies; a saved canopy calendar must not leak into this case.
            if (canopy && !canopySnow && iceRule < 0 && (!hiddenCrown || view.snowUnderTrees())) break;
            boolean nativeSnow = canopy && (!canopySnow || kind == ROOF || kind == SNOW && !naturalBed(source, column, run));
            boolean exposedWater = wetSurface && (iceRule < 0 && !detailed
                    || (!detailed || !canopy) && airAbove(source, column, run, top));

            switch (kind) {
                case WATER -> {
                    if (light < 10 && exposedWater
                            && (iceRule >= 0 ? iceRule == 1 : coldWater(climate, top, detailed))
                            && (!detailed || (waterEdges(source, columnIndex(source, x, z), top - minY - 1) & SHORE) != 0)) {
                        if (ice == null) ice = BlockStateWrapper_neoforge.getIceBlockStateWrapper(level);
                        iceCapRun = run;
                        return cap(column, packed, height, run, ice);
                    }
                }
                case ICE -> {
                    if (height != 1) break;
                    boolean overWater = overWater(source, column, run, top - minY - 1);
                    boolean thaw;
                    if (detailed) {
                        int index = columnIndex(source, x, z);
                        boolean generated = mayBeGenerated(source, index);
                        int wetEdges = waterEdges(source, index, top - minY - 1);
                        // Turbo writes a one-block cap even on a one-deep shore, where there's
                        // no water run beneath it. Don't reinterpret a freestanding block of ice.
                        boolean shallow = top == view.level().getSeaLevel() && (generated || climate.is(BiomeTags.IS_OCEAN))
                                || (wetEdges & WET) != 0;
                        boolean waterCap = overWater || (shallow && naturalBed(source, column, run));
                        boolean cold = iceRule >= 0 ? iceRule == 1 : coldWater(climate, top, true);
                        // Observed ice is evidence, not a prediction. Never undo it in cold, dim
                        // water merely because it's offshore. Re-evaluate generated seasonal caps.
                        thaw = waterCap && (!cold || light > 11 || (generated && (light >= 10 || !exposedWater
                                || ((wetEdges & SHORE) == 0 && !climate.value().coldEnoughToSnow(pos.setY(top - 1))))));
                    } else if (iceRule >= 0) {
                        int index = columnIndex(source, x, z);
                        thaw = iceRule == 0 && (overWater || naturalBed(source, column, run)
                                && ((waterEdges(source, index, top - minY - 1) & WET) != 0
                                || mayBeGenerated(source, index) && top == view.level().getSeaLevel()));
                    } else {
                        thaw = (light > 11 || !DhTurboSeasons.belowFreezing(view.season(), climate, pos))
                                && (overWater || (climate.is(BiomeTags.IS_OCEAN) && top == view.level().getSeaLevel()));
                    }
                    if (thaw) {
                        if (water == null) water = SingletonInjector.INSTANCE.get(IWrapperFactory.class).getWaterBlockStateWrapper(level);
                        replacedRun = run;
                        replacement = water;
                    } else if (overWater) {
                        iceCapRun = run;
                    }
                }
                case ROOF, TERRAIN -> {
                    // Snow on a solid surface changes only the upward face. An opaque cap in the
                    // input can absorb the original wall span when DH reduces the vertical slices.
                    boolean hadSkin = clearedSnowRun >= 0 && clearedSnowRun + 1 == run;
                    IBlockStateWrapper support = source.mapping.getBlockStateWrapper(id);
                    int abovePlant = run;
                    boolean hasSnow = hadSkin ? retainedSnowSkin
                            : ((detailed || canopy) ? light < 10 : kind == ROOF || light <= 11)
                                && coldSnow(climate, canopy, nativeSnow);
                    if (hasSnow && !hadSkin) {
                        if (detailed) {
                            boolean open = airAbove(source, column, run, top);
                            if (!open) abovePlant = vegetationAbove(source, column, run, top);
                            hasSnow = (open || abovePlant < run) && supportsSnow(support, pos.setY(top - 1));
                        } else if (canopy) {
                            hasSnow = supportsCanopySnow(support, pos.setY(top - 1));
                        }
                    }
                    if (hasSnow) {
                        if (abovePlant < run) {
                            // DH can boxify solid plants; the box would obscure the snow top.
                            snowPlantFrom = abovePlant;
                            snowPlantTo = run;
                            int plantSky = FullDataPointUtil.getSkyLight(column.getLong(run - 1));
                            if (plantSky > sky) column = withPoint(column, run, FullDataPointUtil.setSkyLight(packed, plantSky));
                        }
                        if (centerTile && !hadSkin) markSnowTop(source, x, z, top - minY);
                    } else {
                        // A winter grass/mycelium/podzol state can outlive its snow layer in DH's
                        // compressed data. Removing the white top alone leaves snowy wall textures.
                        IBlockStateWrapper exposed = withoutSnowyProperty(support, level);
                        if (exposed != support) {
                            replacedRun = run;
                            replacement = exposed;
                        }
                    }
                }
                case SNOW -> {
                    // DH's visually-equal compression extends the upper material DOWN over
                    // hidden solids. A one-layer snow state can thus represent a whole cliff.
                    int surfaceY = top - 1;
                    pos.setY(surfaceY);
                    boolean waterSkin = wetSurface && (skinBed.is(Blocks.WATER) || iceRule == 0);
                    boolean cold = !waterSkin && light <= (canopy && !detailed ? 9 : 11)
                            && coldSnow(climate, canopy, nativeSnow)
                            && (!detailed || height > 1 || snowSupportBelow(source, column, run, surfaceY));
                    BlockState snow = (BlockState) source.mapping.getBlockStateWrapper(id).getWrappedMcObject();
                    int layers = snow.getValue(SnowLayerBlock.LAYERS);
                    if (height > 1) {
                        if (layers == 8) {
                            if (cold) break; // A stack of full snow layers can be genuine.
                        } else {
                            replacedRun = run;
                            replacement = snowSubstrate(source, column, level, run, x, z, surfaceY - minY);
                            if (!cold) replacement = withoutSnowyProperty(replacement, level);
                            if (cold && centerTile) markSnowTop(source, x, z, surfaceY - minY);
                        }
                        return withPoint(column, run, FullDataPointUtil.setSkyLight(
                                FullDataPointUtil.setHeight(packed, height - 1), Math.max(sky, skyAbove)));
                    }
                    if (clearedSnowRun != -1 || (cold && layers > 3)) break;
                    clearedSnowRun = run;
                    canPlace = true;
                    retainedSnowSkin = cold;
                    if (cold && centerTile) markSnowTop(source, x, z, surfaceY - minY);
                    skyAbove = Math.max(skyAbove, sky);
                    if (run + 1 < column.size()) {
                        long support = column.getLong(run + 1);
                        if (FullDataPointUtil.getBottomY(support) + FullDataPointUtil.getHeight(support) == surfaceY - minY) {
                            // Projected air doesn't forward the layer's light in DH. Without
                            // this a newly exposed solid keeps the zero light from under snow.
                            long lit = FullDataPointUtil.setSkyLight(support, Math.max(skyAbove, FullDataPointUtil.getSkyLight(support)));
                            lit = FullDataPointUtil.setBlockLight(lit, (byte) Math.max(light, FullDataPointUtil.getBlockLight(support)));
                            if (lit != support) column = withPoint(column, run + 1, lit);
                        }
                    }
                    continue;
                }
                default -> throw new IllegalStateException("Unknown LOD surface kind: " + kind);
            }
            break;
        }
        return column;
    }

    private boolean coldWater(Holder<Biome> climate, int top, boolean detailed) {
        return DhTurboSeasons.waterBelowFreezing(view.season(), climate, pos.setY(top), detailed)
                && DhTurboSeasons.waterBelowFreezing(view.season(), climate, pos.setY(top - 1), detailed);
    }

    private int iceCalendar(Holder<Biome> climate) {
        Object draft = view.editorDraft();
        return draft == null ? DhTurboSeasons.iceCalendar(view.season(), climate) : DhTurboSeasons.editorIce(draft, climate);
    }

    private boolean coldSnow(Holder<Biome> climate, boolean canopy, boolean nativeSnow) {
        if (!nativeSnow) {
            Object draft = view.editorDraft();
            if (draft == null) return DhTurboSeasons.coldInSeason(view.season(), climate, pos, canopy);
            int snow = DhTurboSeasons.editorSnow(draft, climate, canopy, pos);
            if (snow >= 0) return snow > 0;
        }
        return climate.value().hasPrecipitation() && DhTurboSeasons.belowFreezing(view.season(), climate, pos);
    }

    private static boolean mayBeGenerated(FullDataSourceV2 source, int index) {
        // Turbo preview/full are NOISE/FEATURES. DH's real chunk extraction writes LIGHT.
        // DOWN_SAMPLED no longer has the original provenance; only reinterpret water-shaped caps.
        byte step = source.columnGenerationSteps.getByte(index);
        return step == EDhApiWorldGenerationStep.NOISE.value || step == EDhApiWorldGenerationStep.FEATURES.value
                || step == EDhApiWorldGenerationStep.DOWN_SAMPLED.value;
    }

    // Turbo stores naturally cold ice as a one-block cap. A new prediction needs
    // a sampled bank, not just cold water, and existing ice never extends it inland.
    private static final int WET = 1, SHORE = 2;

    private int waterEdges(FullDataSourceV2 source, int index, int y) {
        int x = index / 64, z = index % 64;
        return waterEdge(source, x - 1, z, y) | waterEdge(source, x + 1, z, y)
                | waterEdge(source, x, z - 1, y) | waterEdge(source, x, z + 1, y);
    }

    private int waterEdge(FullDataSourceV2 source, int x, int z, int y) {
        LongArrayList neighbor = source.tryGetColumnAtRelPos(x, z);
        if (neighbor == null) return 0; // Missing samples (including beyond the tile) aren't a shore.
        for (int i = 0; i < neighbor.size(); i++) {
            long p = neighbor.getLong(i);
            int bottom = FullDataPointUtil.getBottomY(p);
            if (y < bottom) continue;
            int height = FullDataPointUtil.getHeight(p), id = FullDataPointUtil.getId(p);
            if (y >= bottom + height || id >= paletteSize) return 0;
            IBlockStateWrapper wrapper = source.mapping.getBlockStateWrapper(id);
            if (wrapper == null || !(wrapper.getWrappedMcObject() instanceof BlockState state)) return 0;
            if (state.getFluidState().is(FluidTags.WATER) || state.is(Blocks.ICE)) return WET;
            return wrapper.isSolid() ? SHORE : 0;
        }
        return 0;
    }

    private int vegetationAbove(FullDataSourceV2 source, LongArrayList column, int run, int top) {
        if (top >= view.level().getMaxBuildHeight()) return run;
        int y = top - minY;
        int first = run;
        while (first > 0) {
            long point = column.getLong(first - 1);
            if (FullDataPointUtil.getBottomY(point) != y) break;
            int id = FullDataPointUtil.getId(point);
            if (id >= paletteSize || surfaceKind(source.mapping.getBlockStateWrapper(id), id) != VEGETATION) break;
            y += FullDataPointUtil.getHeight(point);
            first--;
        }
        return first;
    }

    private boolean airAbove(FullDataSourceV2 source, LongArrayList column, int run, int top) {
        if (top >= view.level().getMaxBuildHeight()) return false;
        if (run == 0 || run - 1 == clearedSnowRun) return true;
        long above = column.getLong(run - 1);
        if (FullDataPointUtil.getBottomY(above) > top - minY) return true;
        int id = FullDataPointUtil.getId(above);
        IBlockStateWrapper wrapper = id < paletteSize ? source.mapping.getBlockStateWrapper(id) : null;
        return wrapper != null && wrapper.isAir();
    }

    private IBlockStateWrapper supportBelow(FullDataSourceV2 source, LongArrayList column, int run) {
        if (run + 1 >= column.size()) return null;
        long next = column.getLong(run + 1);
        int id = FullDataPointUtil.getId(next);
        return id < paletteSize && FullDataPointUtil.getBottomY(next) + FullDataPointUtil.getHeight(next)
                == FullDataPointUtil.getBottomY(column.getLong(run)) ? source.mapping.getBlockStateWrapper(id) : null;
    }

    private boolean naturalBed(FullDataSourceV2 source, LongArrayList column, int run) {
        var below = supportBelow(source, column, run);
        return below != null && below.getWrappedMcObject() instanceof BlockState state && naturalSurface(state);
    }

    private boolean snowSupportBelow(FullDataSourceV2 source, LongArrayList column, int run, int surfaceY) {
        var below = supportBelow(source, column, run);
        return below != null && supportsSnow(below, pos.setY(surfaceY - 1));
    }

    private static boolean supportsSnow(IBlockStateWrapper wrapper, BlockPos pos) {
        // SnowLayerBlock.canSurvive, evaluated against the cached support state; never look
        // up a chunk from a DH worker. Keep this mod's leaf/blacklist and dry-support rules.
        return wrapper.getWrappedMcObject() instanceof BlockState state && state.getFluidState().isEmpty()
                && !state.is(LeafRules.SNOW_BLACKLIST) && !state.is(BlockTags.LEAVES) && !state.is(DT_LEAVES)
                && !state.is(BlockTags.SNOW_LAYER_CANNOT_SURVIVE_ON)
                && (state.is(BlockTags.SNOW_LAYER_CAN_SURVIVE_ON)
                    // In a DH column these roof shapes have a box top even when
                    // vanilla needs SRM to lay snow on their actual partial shape.
                    || shapedRoof(state)
                    || Block.isFaceFull(state.getCollisionShape(EmptyBlockGetter.INSTANCE, pos), Direction.UP)
                    || isSnowLayer(state) && state.getValue(SnowLayerBlock.LAYERS) == 8);
    }

    private static boolean supportsCanopySnow(IBlockStateWrapper wrapper, BlockPos pos) {
        return wrapper.getWrappedMcObject() instanceof BlockState state && state.getFluidState().isEmpty()
                && !state.is(BlockTags.SNOW_LAYER_CANNOT_SURVIVE_ON)
                && state.isFaceSturdy(EmptyBlockGetter.INSTANCE, pos, Direction.UP);
    }

    private void markSnowTop(FullDataSourceV2 source, int x, int z, int relativeY) {
        snowTops[columnIndex(source, x, z)] = (short) relativeY;
        hasSnowTops = true;
    }

    private LongArrayList withPoint(LongArrayList column, int run, long point) {
        if (column != editedColumn) {
            editedColumn.clear();
            editedColumn.addElements(0, column.elements(), 0, column.size());
        }
        editedColumn.set(run, point);
        return editedColumn;
    }

    private LongArrayList flattenBuriedSnowSkins(LongArrayList column, FullDataSourceV2 source) {
        // A coarse cell combines several surface elevations. Snow from the lower one
        // can end up sandwiched between rock, painting a white stripe down the cliff.
        for (int i = 1; i + 1 < column.size(); i++) {
            long point = column.getLong(i);
            if (FullDataPointUtil.getSkyLight(point) < 14) continue;
            int id = FullDataPointUtil.getId(point);
            if (id >= paletteSize) continue;
            byte kind = surfaceKinds[id];
            if (kind == 0) kind = surfaceKind(source.mapping.getBlockStateWrapper(id), id);
            if (kind != SNOW) continue;
            BlockState snow = (BlockState) source.mapping.getBlockStateWrapper(id).getWrappedMcObject();
            if (snow.getValue(SnowLayerBlock.LAYERS) == 8) continue;
            long above = column.getLong(i - 1), below = column.getLong(i + 1);
            int y = FullDataPointUtil.getBottomY(point);
            if (FullDataPointUtil.getBottomY(above) != y + FullDataPointUtil.getHeight(point)
                    || FullDataPointUtil.getBottomY(below) + FullDataPointUtil.getHeight(below) != y) continue;
            int upperId = FullDataPointUtil.getId(above), lowerId = FullDataPointUtil.getId(below);
            if (upperId >= paletteSize || lowerId >= paletteSize
                    || !solidSubstrate(source.mapping.getBlockStateWrapper(upperId))
                    || !solidSubstrate(source.mapping.getBlockStateWrapper(lowerId))) continue;
            column = withPoint(column, i, FullDataPointUtil.setId(point, lowerId));
        }
        return column;
    }

    private IBlockStateWrapper snowSubstrate(FullDataSourceV2 source, LongArrayList column, IClientLevelWrapper level,
                                              int run, int x, int z, int surfaceY) {
        // The original material was discarded. Prefer exposed terrain at this elevation
        // to stretching a cave floor or bedrock up the mountain. Inspect only surface runs.
        int index = columnIndex(source, x, z);
        int rx = index / 64, rz = index % 64;
        for (int axis = 0; axis < 2; axis++) {
            // An adjacent DTO contains just one edge; make the same choice with a full DTO.
            if (axis == 0 ? rx == 0 || rx == 63 : rz == 0 || rz == 63) continue;
            for (int delta = -1; delta <= 1; delta += 2) {
                LongArrayList neighbor = source.getColumnAtRelPos(rx + (axis == 0 ? delta : 0), rz + (axis == 1 ? delta : 0));
                if (neighbor == null) continue;
                for (int i = 0; i < Math.min(3, neighbor.size()); i++) {
                    long p = neighbor.getLong(i);
                    int id = FullDataPointUtil.getId(p), height = FullDataPointUtil.getHeight(p);
                    if (height == 0 || id >= paletteSize) break;
                    IBlockStateWrapper block = source.mapping.getBlockStateWrapper(id);
                    byte kind = surfaceKind(block, id);
                    if (kind == OPEN || (height == 1 && kind == SNOW)) continue;
                    if (Math.abs(FullDataPointUtil.getBottomY(p) + height - surfaceY) <= 1 && solidSubstrate(block)) return block;
                    break;
                }
            }
        }
        if (run + 1 < column.size()) {
            long below = column.getLong(run + 1);
            int id = FullDataPointUtil.getId(below);
            if (id < paletteSize && FullDataPointUtil.getBottomY(below) + FullDataPointUtil.getHeight(below)
                    == FullDataPointUtil.getBottomY(column.getLong(run))) {
                IBlockStateWrapper block = source.mapping.getBlockStateWrapper(id);
                if (solidSubstrate(block)) return block;
            }
        }
        return BlockStateWrapper_neoforge.fromBlockState(Blocks.STONE.defaultBlockState(), level);
    }

    private static IBlockStateWrapper withoutSnowyProperty(IBlockStateWrapper wrapper, IClientLevelWrapper level) {
        if (wrapper.getWrappedMcObject() instanceof BlockState state && state.hasProperty(BlockStateProperties.SNOWY)
                && state.getValue(BlockStateProperties.SNOWY)) {
            return BlockStateWrapper_neoforge.fromBlockState(state.setValue(BlockStateProperties.SNOWY, false), level);
        }
        return wrapper;
    }

    private static boolean isSnowLayer(BlockState state) {
        return state.getBlock() instanceof SnowLayerBlock && state.hasProperty(SnowLayerBlock.LAYERS);
    }

    private static boolean solidSubstrate(IBlockStateWrapper block) {
        return block.isSolid() && !block.isLiquid() && block.getOpacity() == 16
                && block.getWrappedMcObject() instanceof BlockState state && !state.is(BlockTags.LEAVES)
                && !isSnowLayer(state) && !state.is(Blocks.ICE) && !state.is(Blocks.BEDROCK);
    }

    private LongArrayList cap(LongArrayList column, long packed, int height, int run, IBlockStateWrapper surface) {
        replacedRun = run;
        replacement = surface;
        if (height == 1) return column;
        // The temporary top run keeps the original palette ID for its biome and lighting.
        // Use the same run index for geometry and texture; never edit DH's cached points or palette.
        long upper = FullDataPointUtil.setBottomY(FullDataPointUtil.setHeight(packed, 1),
                FullDataPointUtil.getBottomY(packed) + height - 1);
        long lower = FullDataPointUtil.setHeight(packed, height - 1);
        if (column == editedColumn) {
            editedColumn.set(run, upper);
            editedColumn.add(run + 1, lower);
        } else {
            editedColumn.clear();
            editedColumn.addElements(0, column.elements(), 0, run);
            editedColumn.add(upper);
            editedColumn.add(lower);
            editedColumn.addElements(run + 2, column.elements(), run + 1, column.size() - run - 1);
        }
        return editedColumn;
    }

    public IBlockStateWrapper project(IBlockStateWrapper wrapper, long packed, int run) {
        if (view == null) return wrapper;
        if (run == replacedRun) return replacement;
        if (run == clearedSnowRun || run == crownSkinRun || run >= snowPlantFrom && run < snowPlantTo
                || (view.hideLeaves() && wrapper != null
                && surfaceKind(wrapper, FullDataPointUtil.getId(packed)) == DECIDUOUS)) return air();
        return wrapper;
    }

    public IBlockStateWrapper texture(IBlockStateWrapper wrapper, int run) {
        return run == replacedRun ? replacement : wrapper;
    }

    public boolean underIceCap(int run) {
        return iceCapRun >= 0 && run == iceCapRun + 1;
    }

    private static boolean overWater(FullDataSourceV2 source, LongArrayList column, int run, int bottom) {
        if (run + 1 >= column.size()) return false;
        long below = column.getLong(run + 1);
        if (FullDataPointUtil.getBottomY(below) + FullDataPointUtil.getHeight(below) != bottom) return false;
        int id = FullDataPointUtil.getId(below);
        if (id < 0 || id > source.mapping.getMaxValidId()) return false;
        IBlockStateWrapper support = source.mapping.getBlockStateWrapper(id);
        return support != null && support.getWrappedMcObject() instanceof BlockState state && state.is(Blocks.WATER);
    }

    public boolean snowTop(short x, short y, short z, short width) {
        return hasSnowTops && y > 0 && snowTops[(x / width) * 64 + z / width] == y;
    }

    private static boolean naturalSurface(BlockState state) {
        return state.is(BlockTags.DIRT) || state.is(BlockTags.SAND) || state.is(BlockTags.BASE_STONE_OVERWORLD)
                || state.is(Blocks.GRAVEL) || state.is(Blocks.CLAY);
    }

    private static boolean shapedRoof(BlockState state) {
        return state.is(BlockTags.STAIRS) || state.is(BlockTags.SLABS);
    }

    private byte surfaceKind(IBlockStateWrapper wrapper, int id) {
        if (id >= paletteSize) return classify(wrapper);
        byte kind = surfaceKinds[id];
        if (kind == 0) surfaceKinds[id] = kind = classify(wrapper);
        return kind;
    }

    private static byte classify(IBlockStateWrapper wrapper) {
        if (wrapper == null) return COVER;
        if (wrapper.isAir()) return OPEN;
        if (!(wrapper.getWrappedMcObject() instanceof BlockState state)) return COVER;
        if (LeafRules.isDeciduousLeaf(state)) return DECIDUOUS;
        if (!state.is(LeafRules.SNOW_BLACKLIST) && (state.is(BlockTags.LEAVES) || state.is(DT_LEAVES))) return LEAVES;
        if (state.is(LeafRules.SNOW_BLACKLIST) || state.is(Blocks.SNOW_BLOCK)
                || state.is(Blocks.PACKED_ICE) || state.is(Blocks.BLUE_ICE)) return COVER;
        if (isSnowLayer(state)) return SNOW;
        if (state.is(Blocks.ICE)) return ICE;
        if (state.is(Blocks.WATER)) return state.getFluidState().isSource() ? WATER : COVER;
        if (!state.getFluidState().isEmpty()) return COVER;
        if (shapedRoof(state)) return ROOF;
        if (state.getBlock() instanceof BushBlock || !wrapper.isSolid() && state.canBeReplaced()
                || SRM_LOADED && !state.blocksMotion() && SrmBridge.canContain(state)) return VEGETATION;
        if (!wrapper.isSolid()) return OPEN;
        if (!naturalSurface(state)) return ROOF;
        return state.is(BlockTags.SNOW_LAYER_CANNOT_SURVIVE_ON) ? COVER : TERRAIN;
    }

    private IBlockStateWrapper air() {
        if (air == null) air = SingletonInjector.INSTANCE.get(IWrapperFactory.class).getAirBlockStateWrapper();
        return air;
    }

    private static int columnIndex(FullDataSourceV2 source, int x, int z) {
        int detail = source.getDataDetailLevel();
        long tile = source.getPos();
        int relX = (x - DhSectionPos.getMinCornerBlockX(tile)) >> detail;
        int relZ = (z - DhSectionPos.getMinCornerBlockZ(tile)) >> detail;
        return FullDataSourceV2.relativePosToIndex(relX, relZ);
    }
}

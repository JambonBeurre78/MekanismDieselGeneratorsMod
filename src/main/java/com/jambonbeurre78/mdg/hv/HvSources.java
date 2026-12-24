package com.jambonbeurre78.mdg.hv;

import com.jambonbeurre78.mdg.refinery.QuarterSpreadPlacement;
import com.jambonbeurre78.mdg.refinery.RefinerySiteStructure;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The producers and consumers of a world, found from the structure placements without generating any of them: a candidate
 * chunk comes from the placement's own formula (the seed and the grid), is kept when the biome there suits the structure
 * (one lookup; villages) or when the structure itself says it would generate there (the refinery site, whose verdict is
 * cached). Villages: every random-spread structure set holding a structure of the village tag, vanilla or modded.
 */
final class HvSources implements HvNetwork.Sources {
    private record VillageSet(int index, RandomSpreadStructurePlacement placement, List<Holder<Structure>> structures) {}

    /** The refinery site's exclusion zone round villages (structure_set/refinery_site_*.json), in chunks. */
    private static final int SITE_VILLAGE_RANGE = 12;
    /** The hillside power station's exclusion zone round villages (structure_set/hill_plant.json), in chunks. */
    private static final int PLANT_VILLAGE_RANGE = 8;

    private final Structure.GenerationContext ctx;
    private final Map<Long, Boolean> memo;
    private final List<VillageSet> villageSets = new ArrayList<>();
    private RandomSpreadStructurePlacement sitePlacement;
    private Structure site;
    private RandomSpreadStructurePlacement plantPlacement;
    /** Debug (HvDump): false leaves the hillside power stations out, as before they were producers (1.5.0-beta.51). */
    boolean withHillPlants = true;
    private Structure plant;

    HvSources(Structure.GenerationContext ctx, Map<Long, Boolean> memo) {
        this.ctx = ctx;
        this.memo = memo;
        var sets = ctx.registryAccess().registryOrThrow(Registries.STRUCTURE_SET);
        int i = 0;
        for (StructureSet set : sets) {
            i++;
            if (set.placement().getClass() != RandomSpreadStructurePlacement.class) continue;
            List<Holder<Structure>> villages = new ArrayList<>();
            for (var e : set.structures()) if (e.structure().is(StructureTags.VILLAGE)) villages.add(e.structure());
            if (!villages.isEmpty()) villageSets.add(new VillageSet(i, (RandomSpreadStructurePlacement) set.placement(), villages));
        }
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("mekanismdieselgenerators", "refinery_site_0");
        Optional<StructureSet> s0 = sets.getOptional(id);
        if (s0.isPresent() && s0.get().placement() instanceof QuarterSpreadPlacement q) {
            sitePlacement = q;
            site = ctx.registryAccess().registryOrThrow(Registries.STRUCTURE).get(id);
        }
        ResourceLocation pid = ResourceLocation.fromNamespaceAndPath("mekanismdieselgenerators", "hill_plant");
        Optional<StructureSet> ps = sets.getOptional(pid);
        if (ps.isPresent() && ps.get().placement().getClass() == RandomSpreadStructurePlacement.class) {
            plantPlacement = (RandomSpreadStructurePlacement) ps.get().placement();
            plant = ctx.registryAccess().registryOrThrow(Registries.STRUCTURE).get(pid);
        }
    }

    private Structure.GenerationContext at(ChunkPos pos, Structure s) {
        return new Structure.GenerationContext(ctx.registryAccess(), ctx.chunkGenerator(), ctx.biomeSource(), ctx.randomState(),
                ctx.structureTemplateManager(), ctx.seed(), pos, ctx.heightAccessor(), h -> s.biomes().contains(h));
    }

    private boolean villageBiome(VillageSet vs, ChunkPos c) {
        long k = ChunkPos.asLong(c.x, c.z) * 131 + vs.index;
        Boolean known = memo.get(k);
        if (known != null) return known;
        boolean ok = false;
        int x = c.getMiddleBlockX(), z = c.getMiddleBlockZ();
        int top = ctx.chunkGenerator().getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, ctx.heightAccessor(), ctx.randomState());
        if (top > ctx.chunkGenerator().getSeaLevel()) {
            Holder<Biome> b = ctx.biomeSource().getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(top), QuartPos.fromBlock(z), ctx.randomState().sampler());
            for (Holder<Structure> s : vs.structures) if (s.value().biomes().contains(b)) { ok = true; break; }
        }
        memo.put(k, ok);
        return ok;
    }

    @Override
    public List<int[]> villages(int minX, int minZ, int maxX, int maxZ) {
        List<int[]> out = new ArrayList<>();
        for (VillageSet vs : villageSets) {
            int sp = vs.placement.spacing();
            for (int gx = Math.floorDiv(minX >> 4, sp); gx <= Math.floorDiv(maxX >> 4, sp); gx++)
                for (int gz = Math.floorDiv(minZ >> 4, sp); gz <= Math.floorDiv(maxZ >> 4, sp); gz++) {
                    ChunkPos c = vs.placement.getPotentialStructureChunk(ctx.seed(), gx * sp, gz * sp);
                    int x = c.getMiddleBlockX(), z = c.getMiddleBlockZ();
                    if (x < minX || x > maxX || z < minZ || z > maxZ) continue;
                    if (villageBiome(vs, c)) out.add(new int[]{x, z});
                }
        }
        return out;
    }

    /** Is a village's chunk (any biome) within `range` chunks of c: the refinery site keeps away from them. */
    private boolean villageNear(ChunkPos c, int range) {
        for (VillageSet vs : villageSets) {
            int sp = vs.placement.spacing();
            for (int gx = Math.floorDiv(c.x - range, sp); gx <= Math.floorDiv(c.x + range, sp); gx++)
                for (int gz = Math.floorDiv(c.z - range, sp); gz <= Math.floorDiv(c.z + range, sp); gz++) {
                    ChunkPos v = vs.placement.getPotentialStructureChunk(ctx.seed(), gx * sp, gz * sp);
                    if (Math.abs(v.x - c.x) <= range && Math.abs(v.z - c.z) <= range) return true;
                }
        }
        return false;
    }

    /** Hillside power stations (their switchyard feeds the grid): the placement's chunk when the structure would generate
     *  there (verdict cached by the structure), centred on the station, its half footprint with the earthworks. */
    private void hillPlants(int minX, int minZ, int maxX, int maxZ, List<int[]> out) {
        if (plant == null || !withHillPlants) return;
        int sp = plantPlacement.spacing();
        for (int gx = Math.floorDiv(minX >> 4, sp); gx <= Math.floorDiv(maxX >> 4, sp); gx++)
            for (int gz = Math.floorDiv(minZ >> 4, sp); gz <= Math.floorDiv(maxZ >> 4, sp); gz++) {
                ChunkPos c = plantPlacement.getPotentialStructureChunk(ctx.seed(), gx * sp, gz * sp);
                int x = c.getMiddleBlockX(), z = c.getMiddleBlockZ();
                if (x < minX || x > maxX || z < minZ || z > maxZ) continue;
                long k = ChunkPos.asLong(c.x, c.z) * 131 + 11;
                Boolean ok = memo.get(k);
                if (ok == null) {
                    ok = !villageNear(c, PLANT_VILLAGE_RANGE) && plant.findValidGenerationPoint(at(c, plant)).isPresent();
                    memo.put(k, ok);
                }
                if (!ok) continue;
                // the line starts on the station's own switchyard pylon (HillPlantPiece places it, with the step-up transformer)
                var l = com.jambonbeurre78.mdg.hillplant.HillPlantStructure.layoutAt(at(c, plant));
                if (l == null) continue;
                var py = com.jambonbeurre78.mdg.hillplant.HillPlantPiece.pylon(l);
                int[] fp = com.jambonbeurre78.mdg.hillplant.HillPlantPiece.footprint(l);   // its line keeps out of the site
                out.add(new int[]{py.origin().getX(), py.origin().getY(), py.origin().getZ(), py.heading().get2DDataValue(), -1, fp[0], fp[1], fp[2], fp[3]});
            }
    }

    @Override
    public List<int[]> producers(int minX, int minZ, int maxX, int maxZ) {
        List<int[]> out = new ArrayList<>();
        hillPlants(minX, minZ, maxX, maxZ, out);
        if (site == null) return out;
        var off = RefinerySiteStructure.OFFSETS[0];
        int sp = sitePlacement.spacing();
        int range = SITE_VILLAGE_RANGE;
        for (int gx = Math.floorDiv(minX >> 4, sp) - 1; gx <= Math.floorDiv(maxX >> 4, sp) + 1; gx++)
            for (int gz = Math.floorDiv(minZ >> 4, sp) - 1; gz <= Math.floorDiv(maxZ >> 4, sp) + 1; gz++) {
                ChunkPos shared = ((QuarterSpreadPlacement) sitePlacement).sharedChunk(ctx.seed(), gx * sp + off.getX(), gz * sp + off.getZ());
                int x = shared.getMiddleBlockX(), z = shared.getMiddleBlockZ();
                if (x < minX || x > maxX || z < minZ || z > maxZ) continue;
                long k = ChunkPos.asLong(shared.x, shared.z) * 131 + 7;
                Boolean ok = memo.get(k);
                if (ok == null) {
                    ok = !(range > 0 && villageNear(shared, range))
                            && site.findValidGenerationPoint(at(new ChunkPos(shared.x + off.getX(), shared.z + off.getZ()), site)).isPresent();
                    memo.put(k, ok);
                }
                if (ok) out.add(new int[]{x, z, RefinerySiteStructure.sizeX() / 2, RefinerySiteStructure.sizeZ() / 2});
            }
        return out;
    }
}

package com.jambonbeurre78.mdg.mixin;

import com.jambonbeurre78.mdg.worldgen.LocateBudget;
import com.mojang.datafixers.util.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Set;

/** Puts the time limit of {@link LocateBudget} on the vanilla structure search. */
@Mixin(ChunkGenerator.class)
public abstract class LocateBudgetMixin {
    @Inject(method = "findNearestMapStructure", at = @At("HEAD"))
    private void mdg$startSearch(ServerLevel level, HolderSet<Structure> structures, BlockPos pos, int radius, boolean skipKnown,
                                 CallbackInfoReturnable<Pair<BlockPos, Holder<Structure>>> cir) {
        LocateBudget.start();
    }

    @Inject(method = "findNearestMapStructure", at = @At("RETURN"))
    private void mdg$endSearch(ServerLevel level, HolderSet<Structure> structures, BlockPos pos, int radius, boolean skipKnown,
                               CallbackInfoReturnable<Pair<BlockPos, Holder<Structure>>> cir) {
        LocateBudget.stop();
    }

    @Inject(method = "getStructureGeneratingAt", at = @At("HEAD"), cancellable = true)
    private static void mdg$skipPastBudget(Set<Holder<Structure>> structures, LevelReader level, StructureManager manager, boolean skipKnown,
                                           StructurePlacement placement, ChunkPos pos, CallbackInfoReturnable<Pair<BlockPos, Holder<Structure>>> cir) {
        if (LocateBudget.exceeded(structures)) cir.setReturnValue(null);
    }
}

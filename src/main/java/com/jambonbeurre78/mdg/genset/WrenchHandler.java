package com.jambonbeurre78.mdg.genset;

import com.jambonbeurre78.mdg.MDG;
import com.jambonbeurre78.mdg.cooling.CoolingTowerControllerBlockEntity;
import com.jambonbeurre78.mdg.cooling.CoolingTowerValveBlock;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Right click with a wrench (tag mekanismdieselgenerators:wrenches: the genset wrench, the Create
 * wrench and c:tools/wrench):
 * - on a construction block: forms the genset;
 * - on a cooling tower valve: switches input / output;
 * - on a cooling tower controller: checks the structure again;
 * - on a side of a fluid pipe: auto, pull, off.
 * - on a side of an item tube: normal, pull, off (sneaking: takes the glass out).
 * - on a side of a power cable: open, closed.
 * - sneaking on a block with a skin (industrial casing, motors, switchgear): next finish (skin/).
 */
public final class WrenchHandler {
    private WrenchHandler() {}

    public static final TagKey<Item> WRENCHES = TagKey.create(Registries.ITEM, MDG.id("wrenches"));

    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!event.getItemStack().is(WRENCHES)) return;
        Level level = event.getLevel();
        BlockState state = level.getBlockState(event.getPos());
        boolean handled = false;
        if (event.getEntity().isShiftKeyDown() && state.getBlock() instanceof com.jambonbeurre78.mdg.skin.Skinnable
                && com.jambonbeurre78.mdg.skin.Skins.prop(state) != null) {
            if (!level.isClientSide) com.jambonbeurre78.mdg.skin.Skins.cycle(level, event.getPos(), state, event.getEntity());
            handled = true;
        } else if (state.getBlock() instanceof com.jambonbeurre78.mdg.machines.FuelMachineBlock fm) {
            if (!event.getEntity().isShiftKeyDown()) return;
            if (!level.isClientSide) fm.dismantle(level, event.getPos(), state, event.getEntity());
            handled = true;
        } else if (state.getBlock() instanceof com.jambonbeurre78.mdg.pipe.FluidPipeBlock) {
            if (!level.isClientSide) com.jambonbeurre78.mdg.pipe.FluidPipeBlock.wrench(level, event.getPos(), state, event.getHitVec(), event.getEntity());
            handled = true;
        } else if (state.getBlock() instanceof com.jambonbeurre78.mdg.itemtube.ItemTubeBlock) {
            if (!level.isClientSide) com.jambonbeurre78.mdg.itemtube.ItemTubeBlock.wrench(level, event.getPos(), state, event.getHitVec(), event.getEntity());
            handled = true;
        } else if (state.getBlock() instanceof com.jambonbeurre78.mdg.cable.PowerCableBlock) {
            if (!level.isClientSide) com.jambonbeurre78.mdg.cable.PowerCableBlock.wrench(level, event.getPos(), state, event.getHitVec(), event.getEntity());
            handled = true;
        } else if (state.getBlock() instanceof ConstructionBlock) {
            if (!level.isClientSide) Multiblock.tryForm(level, event.getPos(), event.getEntity());
            handled = true;
        } else if (state.getBlock() instanceof CoolingTowerValveBlock) {
            if (!level.isClientSide) CoolingTowerValveBlock.toggleMode(level, event.getPos(), state, event.getEntity());
            handled = true;
        } else if (level.getBlockEntity(event.getPos()) instanceof CoolingTowerControllerBlockEntity be) {
            if (!level.isClientSide) be.validate(event.getEntity());
            handled = true;
        }
        if (handled) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
        }
    }
}

package com.jambonbeurre78.mdg.skin;

import com.jambonbeurre78.mdg.MDG;
import com.jambonbeurre78.mdg.genset.MachineData;
import com.jambonbeurre78.mdg.genset.MachineType;
import com.jambonbeurre78.mdg.genset.Multiblock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Skins: a block state property, so a skin costs nothing at runtime (one model per state). The skin of a placed block
 * is kept by the item (the block state component, written only when it is not the default so plain stacks still
 * merge) and by middle click.
 */
public final class Skins {
    private Skins() {}

    public static final String PROP = "skin";

    @Nullable
    public static IntegerProperty prop(BlockState state) {
        for (Property<?> p : state.getProperties()) if (p.getName().equals(PROP) && p instanceof IntegerProperty ip) return ip;
        return null;
    }

    public static int get(BlockState state) {
        IntegerProperty p = prop(state);
        return p == null ? 0 : state.getValue(p);
    }

    public static BlockState with(BlockState state, int skin) {
        IntegerProperty p = prop(state);
        return p == null ? state : state.setValue(p, Math.max(0, Math.min(skin, p.getPossibleValues().size() - 1)));
    }

    /** Lang component of the skin of a state, e.g. "Cream". */
    public static Component name(BlockState state) {
        IntegerProperty p = prop(state);
        SkinSet set = SkinSet.of(p);
        return Component.translatable("skin." + MDG.MODID + "." + set.group + "." + set.keys[state.getValue(p)]);
    }

    /** The stack with the skin of the state (nothing added for the default one). */
    public static ItemStack mark(ItemStack stack, BlockState state) {
        IntegerProperty p = prop(state);
        if (p != null && state.getValue(p) != 0 && stack.getItem() instanceof BlockItem) {
            stack.set(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY.with(p, state.getValue(p)));
        }
        return stack;
    }

    /** Drops of a block: the ones that are its own item keep its skin. */
    public static List<ItemStack> markDrops(List<ItemStack> drops, Block block, BlockState state) {
        for (ItemStack s : drops) if (s.getItem() instanceof BlockItem bi && bi.getBlock() == block) mark(s, state);
        return drops;
    }

    /** The skin an item stack carries (0 = default), read by the item model property. */
    public static int of(ItemStack stack) {
        BlockItemStateProperties c = stack.get(DataComponents.BLOCK_STATE);
        if (c == null) return 0;
        Integer v = c.properties().get(PROP) == null ? null : parse(c.properties().get(PROP));
        return v == null ? 0 : v;
    }

    private static Integer parse(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Sneak + right click with a wrench: next skin, said in the action bar. Server side. */
    public static void cycle(Level level, BlockPos pos, BlockState state, Player player) {
        IntegerProperty p = prop(state);
        if (p == null || !(state.getBlock() instanceof Skinnable sk)) return;
        int next = (state.getValue(p) + 1) % p.getPossibleValues().size();
        sk.paint(level, pos, state, next);
        player.displayClientMessage(Component.translatable("message." + MDG.MODID + ".skin", name(with(state, next))), true);
        level.playSound(null, pos, net.minecraft.sounds.SoundEvents.BRUSH_GENERIC, net.minecraft.sounds.SoundSource.BLOCKS, 0.8f, 1.2f);
    }

    /** Every cell of a formed motor, and the memory that gives the skin back when it is formed again. */
    public static void paintMotor(Level level, MachineType type, BlockPos origin, Direction facing, int skin) {
        MachineData data = MachineData.get(type);
        Multiblock.quietly(() -> {
            for (MachineData.Cell c : data.cells) {
                BlockPos p = Multiblock.toWorld(origin, facing, c.local());
                if (!level.hasChunkAt(p)) continue;
                BlockState s = level.getBlockState(p);
                if (prop(s) != null && s.getValue(prop(s)) != skin) level.setBlock(p, with(s, skin), Block.UPDATE_CLIENTS);
            }
        });
        if (level instanceof ServerLevel sl) MotorSkins.get(sl).set(Multiblock.toWorld(origin, facing, data.controller), skin);
    }
}

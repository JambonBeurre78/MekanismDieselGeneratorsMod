package com.jambonbeurre78.mdg.itemtube;

import com.jambonbeurre78.mdg.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/** The list of an item filter (up to 9 kinds of item, compared without their data). */
public class ItemFilterBlockEntity extends BlockEntity {
    private final List<ItemStack> list = new ArrayList<>();

    public ItemFilterBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.ITEM_FILTER.get(), pos, state);
    }

    public boolean matches(ItemStack s) {
        for (ItemStack f : list) if (ItemStack.isSameItem(f, s)) return true;
        return false;
    }

    public int size() { return list.size(); }

    /** Adds the item, or takes it off when it is there; false when the list is full. Returns true when it was added. */
    public boolean toggle(ItemStack s) {
        for (int i = 0; i < list.size(); i++) {
            if (ItemStack.isSameItem(list.get(i), s)) {
                list.remove(i);
                setChanged();
                return false;
            }
        }
        if (list.size() < ItemFilterBlock.MAX) {
            list.add(s.copyWithCount(1));
            setChanged();
            return true;
        }
        return false;
    }

    public List<ItemStack> list() { return list; }

    public Component describe(boolean invert) {
        MutableComponent c = Component.translatable("message.mekanismdieselgenerators.item_filter." + (invert ? "invert" : "normal")).append(": ");
        if (list.isEmpty()) return c.append(Component.translatable("message.mekanismdieselgenerators.item_filter.empty"));
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) c.append(", ");
            c.append(list.get(i).getHoverName());
        }
        return c;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ListTag l = new ListTag();
        for (ItemStack s : list) l.add(s.save(registries));
        tag.put("Filter", l);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        list.clear();
        for (Tag t : tag.getList("Filter", Tag.TAG_COMPOUND)) ItemStack.parse(registries, t).ifPresent(list::add);
    }
}

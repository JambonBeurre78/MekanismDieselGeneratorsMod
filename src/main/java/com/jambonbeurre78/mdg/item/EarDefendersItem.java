package com.jambonbeurre78.mdg.item;

import com.jambonbeurre78.mdg.MDG;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.EnumMap;
import java.util.List;

/**
 * Ear defenders for engine rooms: worn on the head, they muffle the sounds of the machines of this mod
 * for the player wearing them (client side, see LoopSound).
 */
public class EarDefendersItem extends ArmorItem {
    /** Volume factor of the machine sounds while worn (about -14 dB, like real SNR 30 ear muffs). */
    public static final float MUFFLE = 0.2f;

    public static final DeferredRegister<ArmorMaterial> MATERIALS = DeferredRegister.create(Registries.ARMOR_MATERIAL, MDG.MODID);
    public static final DeferredHolder<ArmorMaterial, ArmorMaterial> MATERIAL = MATERIALS.register("ear_defenders",
            () -> new ArmorMaterial(Util.make(new EnumMap<>(ArmorItem.Type.class), m -> {
                for (ArmorItem.Type t : ArmorItem.Type.values()) m.put(t, t == ArmorItem.Type.HELMET ? 1 : 0);
            }), 8, SoundEvents.ARMOR_EQUIP_LEATHER, () -> Ingredient.of(ItemTags.WOOL),
                    List.of(new ArmorMaterial.Layer(ResourceLocation.fromNamespaceAndPath(MDG.MODID, "ear_defenders"))), 0.0f, 0.0f));

    public EarDefendersItem(Holder<ArmorMaterial> material, Item.Properties props) {
        super(material, ArmorItem.Type.HELMET, props.durability(ArmorItem.Type.HELMET.getDurability(12)));
    }

    public static boolean worn(LivingEntity e) {
        return e != null && e.getItemBySlot(EquipmentSlot.HEAD).getItem() instanceof EarDefendersItem;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.translatable("item.mekanismdieselgenerators.ear_defenders.tooltip").withStyle(ChatFormatting.GRAY));
    }
}

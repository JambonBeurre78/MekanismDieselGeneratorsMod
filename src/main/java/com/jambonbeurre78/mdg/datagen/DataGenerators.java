package com.jambonbeurre78.mdg.datagen;

import com.jambonbeurre78.mdg.MDG;
import net.minecraft.data.DataGenerator;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.data.event.GatherDataEvent;

/** ./gradlew runData writes the recipes to src/generated/resources. */
@EventBusSubscriber(modid = MDG.MODID)
public final class DataGenerators {
    private DataGenerators() {}

    @SubscribeEvent
    public static void gather(GatherDataEvent event) {
        DataGenerator gen = event.getGenerator();
        gen.addProvider(event.includeServer(), new ModRecipeProvider(gen.getPackOutput(), event.getLookupProvider()));
    }
}

package com.jambonbeurre78.mdg;

import com.jambonbeurre78.mdg.genset.WrenchHandler;
import com.jambonbeurre78.mdg.registry.ModBlockEntities;
import com.jambonbeurre78.mdg.registry.ModBlocks;
import com.jambonbeurre78.mdg.registry.ModCapabilities;
import com.jambonbeurre78.mdg.registry.ModCreativeTab;
import com.jambonbeurre78.mdg.registry.ModFluids;
import com.jambonbeurre78.mdg.registry.ModItems;
import com.jambonbeurre78.mdg.registry.ModSounds;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

@Mod(MDG.MODID)
public class MDG {
    public static final String MODID = "mekanismdieselgenerators";
    public static final Logger LOGGER = LogUtils.getLogger();

    public MDG(IEventBus modBus, ModContainer container) {
        ModBlocks.BLOCKS.register(modBus);
        com.jambonbeurre78.mdg.item.EarDefendersItem.MATERIALS.register(modBus);
        ModItems.ITEMS.register(modBus);
        com.jambonbeurre78.mdg.ore.OreEnabledFilter.TYPES.register(modBus);
        ModBlockEntities.BLOCK_ENTITIES.register(modBus);
        com.jambonbeurre78.mdg.mechanic.ModVillagers.POI_TYPES.register(modBus);
        com.jambonbeurre78.mdg.mechanic.ModVillagers.PROFESSIONS.register(modBus);
        ModSounds.SOUNDS.register(modBus);
        ModFluids.FLUID_TYPES.register(modBus);
        ModFluids.FLUIDS.register(modBus);
        ModCreativeTab.TABS.register(modBus);
        com.jambonbeurre78.mdg.registry.ModStructures.TYPES.register(modBus);
        com.jambonbeurre78.mdg.registry.ModStructures.PIECES.register(modBus);
        com.jambonbeurre78.mdg.registry.ModStructures.PLACEMENTS.register(modBus);
        com.jambonbeurre78.mdg.registry.ModStructures.PROCESSORS.register(modBus);
        com.jambonbeurre78.mdg.registry.ModDataComponents.COMPONENTS.register(modBus);
        // community engines: the mdg_engines folder of data packs, and (client) the pack of the sounds servers send
        modBus.addListener(com.jambonbeurre78.mdg.community.EngineDefs::addPacks);
        if (net.neoforged.fml.loading.FMLEnvironment.dist.isClient()) modBus.addListener(com.jambonbeurre78.mdg.client.CommunityClient::addPack);
        com.jambonbeurre78.mdg.registry.ModMenus.MENUS.register(modBus);
        if (net.neoforged.fml.ModList.get().isLoaded("create")) com.jambonbeurre78.mdg.compat.create.CreateCompat.init(modBus);
        modBus.addListener(ModCapabilities::register);
        modBus.addListener(com.jambonbeurre78.mdg.registry.ModTags::registerDataMaps);
        modBus.addListener(net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent.class, e -> logStateCount());

        container.registerConfig(ModConfig.Type.SERVER, Config.SERVER_SPEC);
        container.registerConfig(ModConfig.Type.CLIENT, Config.CLIENT_SPEC);
        modBus.addListener(net.neoforged.fml.event.config.ModConfigEvent.Loading.class, Config::migrateDefaults);
        modBus.addListener(net.neoforged.fml.event.config.ModConfigEvent.Reloading.class, Config::migrateDefaults);
        // Mods > Mekanism Diesel Generators > Config: NeoForge's config screen (smoke, sounds, server values)
        if (net.neoforged.fml.loading.FMLEnvironment.dist.isClient()) com.jambonbeurre78.mdg.client.ConfigScreenSetup.register(container);

        NeoForge.EVENT_BUS.addListener(WrenchHandler::onRightClickBlock);
        NeoForge.EVENT_BUS.addListener(com.jambonbeurre78.mdg.conn.LegacyConnFix::onChunkLoad);
        NeoForge.EVENT_BUS.addListener(com.jambonbeurre78.mdg.mechanic.ModVillagers::onTrades);
        NeoForge.EVENT_BUS.addListener(com.jambonbeurre78.mdg.command.MdgCommands::register);
    }

    /** Block states the mod registers (each one costs memory and, on the client, a baked model): logged at startup. */
    private static void logStateCount() {
        int states = 0, blocks = 0, connected = 0;
        for (var b : ModBlocks.BLOCKS.getEntries()) {
            int n = b.get().getStateDefinition().getPossibleStates().size();
            states += n;
            blocks++;
            if (b.get() instanceof com.jambonbeurre78.mdg.pipe.FluidPipeBlock || b.get() instanceof com.jambonbeurre78.mdg.cable.PowerCableBlock
                    || b.get() instanceof com.jambonbeurre78.mdg.itemtube.ItemTubeBlock) connected += n;
        }
        LOGGER.info("{} blocks, {} block states ({} of them pipes, cables and tubes)", blocks, states, connected);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}

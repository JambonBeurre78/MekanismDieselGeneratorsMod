package com.jambonbeurre78.mdg.command;

import com.jambonbeurre78.mdg.cooling.CoolingTowerControllerBlock;
import com.jambonbeurre78.mdg.cooling.CoolingTowerControllerBlockEntity;
import com.jambonbeurre78.mdg.cooling.CoolingTowerValveBlock;
import com.jambonbeurre78.mdg.genset.MachineData;
import com.jambonbeurre78.mdg.genset.MachineType;
import com.jambonbeurre78.mdg.genset.Multiblock;
import com.jambonbeurre78.mdg.registry.ModBlocks;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Spawning the multiblocks (op level 2):
 * /mdg spawn <genset|genset12|genset8|genset6> [formed]   construction blocks (or formed) in front of you
 * /mdg spawn offshore_platform [grey|red]   the offshore platform (unpowered; grey or oxide red posts, random if omitted)
 *                                 centred on you, feet of the legs at your height
 * /mdg spawn hill_plant [here]    the hillside power station on a slope near you (here: foot at your feet, uphill ahead)
 * /mdg spawn refinery_site        the refinery site (unpowered, machines formed), centred on you, its ground at your feet
 * /mdg spawn <refinery|oil_press|biodiesel_reactor|oil_blender>   a fuel production machine in front of you
 * /mdg spawn pylon <small|medium|large|xl>   a pylon in front of you (plain blocks, line across your view)
 * /mdg spawn hv_generated       a generated trunk line (30+ pylons, 1.5 to 2.5 km, as in the world) centred on you, along the way you look
 * /mdg spawn hv_line <length> [xl] a test line: step-up, medium (or xl) towers and step-down, strung, along your view
 * /mdg tower [baseRadius] [waistRadius] [levels]          hyperboloid cooling tower in front of you
 * /mdg light <channel> on|off                            switches a wireless light channel (api/LightChannels)
 * /mdg showcase                                          everything side by side: the 4 gensets formed with
 *                                                        their exhaust line and stack, a cooling tower, and a
 *                                                        row with every block of the mod
 */
public final class MdgCommands {
    private MdgCommands() {}

    /** 1.5.0 switched the hillside plant off (empty has_structure biome tag, no spawn command); 1.5.1 brings it back. */
    public static final boolean WIP_STRUCTURES = true;

    public static void register(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> d = event.getDispatcher();
        LiteralArgumentBuilder<CommandSourceStack> spawn = Commands.literal("spawn");
        for (MachineType type : MachineType.values()) {
            spawn.then(Commands.literal(type.id())
                    .executes(c -> spawnGenset(c, type, false))
                    .then(Commands.argument("formed", BoolArgumentType.bool())
                            .executes(c -> spawnGenset(c, type, BoolArgumentType.getBool(c, "formed")))));
        }
        for (var holder : ModBlocks.FUEL_MACHINES) {
            spawn.then(Commands.literal(holder.getId().getPath()).executes(c -> spawnFuelMachine(c, holder.get())));
        }
        spawn.then(Commands.literal("offshore_platform").executes(c -> spawnOffshore(c, c.getSource().getLevel().getRandom().nextBoolean()))
                .then(Commands.literal("grey").executes(c -> spawnOffshore(c, false)))
                .then(Commands.literal("red").executes(c -> spawnOffshore(c, true))));
        spawn.then(Commands.literal("refinery_site").executes(c -> spawnRefinerySite(c, false))
                .then(Commands.literal("no_bus").executes(c -> spawnRefinerySite(c, true))));
        if (WIP_STRUCTURES) spawn.then(Commands.literal("hill_plant").executes(c -> spawnHillPlant(c, false))
                .then(Commands.literal("here").executes(c -> spawnHillPlant(c, true))));
        spawn.then(Commands.literal("pylon")
                .then(Commands.literal("small").executes(c -> spawnPylon(c, com.jambonbeurre78.mdg.hv.HvTemplate.SMALL)))
                .then(Commands.literal("medium").executes(c -> spawnPylon(c, com.jambonbeurre78.mdg.hv.HvTemplate.MEDIUM)))
                .then(Commands.literal("large").executes(c -> spawnPylon(c, com.jambonbeurre78.mdg.hv.HvTemplate.LARGE)))
                .then(Commands.literal("xl").executes(c -> spawnPylon(c, com.jambonbeurre78.mdg.hv.HvTemplate.XL))));
        spawn.then(Commands.literal("hv_generated").executes(c -> {
            CommandSourceStack s = c.getSource();
            var facing = s.getEntity() != null ? s.getEntity().getDirection() : net.minecraft.core.Direction.EAST;
            boolean xl = s.getLevel().getRandom().nextInt(10) < 7;
            int n = com.jambonbeurre78.mdg.hv.HvLineStructure.generateNow(s.getLevel(), BlockPos.containing(s.getPosition()), s.getLevel().getRandom(), facing, xl ? 2500 : 1450, xl);
            if (n == 0) {
                s.sendFailure(Component.literal("No HV line fits here (water, steep ground)"));
                return 0;
            }
            s.sendSuccess(() -> Component.translatable("command.mekanismdieselgenerators.spawned", "Generated HV line (" + n + " pylons)"), true);
            return n;
        }));
        spawn.then(Commands.literal("hv_line").then(Commands.argument("length", IntegerArgumentType.integer(24, 400))
                .executes(c -> spawnHvLine(c, IntegerArgumentType.getInteger(c, "length"), false))
                .then(Commands.literal("xl").executes(c -> spawnHvLine(c, IntegerArgumentType.getInteger(c, "length"), true)))));
        d.register(Commands.literal("mdg").requires(s -> s.hasPermission(2))
                .then(spawn)
                .then(Commands.literal("engines").executes(MdgCommands::listEngines))
                .then(Commands.literal("engine").then(Commands.argument("id", net.minecraft.commands.arguments.ResourceLocationArgument.id())
                        .suggests((c, sb) -> net.minecraft.commands.SharedSuggestionProvider.suggestResource(
                                com.jambonbeurre78.mdg.community.EngineDefs.all(false).keySet(), sb))
                        .executes(MdgCommands::spawnCommunity)))
                .then(Commands.literal("showcase").executes(MdgCommands::showcase))
                .then(Commands.literal("demo").then(Commands.literal("w50").executes(MdgCommands::demoW50))
                        .then(Commands.literal("refinery").executes(MdgCommands::demoRefinery))
                        .then(Commands.literal("refinery_units").executes(MdgCommands::demoRefineryUnits))
                        .then(Commands.literal("refinery_full").executes(MdgCommands::demoRefineryFull)))
                .then(TerrainDump.command())
                .then(Commands.literal("fuel").executes(MdgCommands::fuel))
                .then(Commands.literal("light").then(Commands.argument("channel", IntegerArgumentType.integer(1, com.jambonbeurre78.mdg.api.LightChannels.MAX))
                        .then(Commands.literal("on").executes(c -> light(c, true)))
                        .then(Commands.literal("off").executes(c -> light(c, false)))))
                .then(Commands.literal("oil").executes(c -> oil(c, 8))
                        .then(Commands.argument("radius", IntegerArgumentType.integer(0, 64))
                                .executes(c -> oil(c, IntegerArgumentType.getInteger(c, "radius")))))
                .then(Commands.literal("start").executes(c -> startStop(c, true, 48))
                        .then(Commands.argument("radius", IntegerArgumentType.integer(1, 48))
                                .executes(c -> startStop(c, true, IntegerArgumentType.getInteger(c, "radius")))))
                .then(Commands.literal("stop").executes(c -> startStop(c, false, 48))
                        .then(Commands.argument("radius", IntegerArgumentType.integer(1, 48))
                                .executes(c -> startStop(c, false, IntegerArgumentType.getInteger(c, "radius")))))
                .then(Commands.literal("tower")
                        .executes(c -> spawnTower(c, 8.5, 4.8, 28))
                        .then(Commands.argument("baseRadius", DoubleArgumentType.doubleArg(2.5, 15))
                                .executes(c -> spawnTower(c, DoubleArgumentType.getDouble(c, "baseRadius"), 0, 0))
                                .then(Commands.argument("waistRadius", DoubleArgumentType.doubleArg(1.5, 15))
                                        .executes(c -> spawnTower(c, DoubleArgumentType.getDouble(c, "baseRadius"),
                                                DoubleArgumentType.getDouble(c, "waistRadius"), 0))
                                        .then(Commands.argument("levels", IntegerArgumentType.integer(3, 64))
                                                .executes(c -> spawnTower(c, DoubleArgumentType.getDouble(c, "baseRadius"),
                                                        DoubleArgumentType.getDouble(c, "waistRadius"),
                                                        IntegerArgumentType.getInteger(c, "levels"))))))));
    }

    /** Switches a wireless light channel of this dimension (what a PLC does through api/LightChannels). */
    private static int light(CommandContext<CommandSourceStack> c, boolean on) {
        int ch = IntegerArgumentType.getInteger(c, "channel");
        com.jambonbeurre78.mdg.api.LightChannels.setChannel(c.getSource().getLevel(), ch, on);
        c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.translatable("message.mekanismdieselgenerators.light.channel", ch,
                net.minecraft.network.chat.Component.translatable(on ? "message.mekanismdieselgenerators.light.on" : "message.mekanismdieselgenerators.light.off")), true);
        return 1;
    }

    /** A whole Wartsila plant (compat/create/W50Demo): needs Create. */
    private static int demoW50(CommandContext<CommandSourceStack> c) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) return 0;
        com.jambonbeurre78.mdg.compat.create.W50Demo.build(c.getSource().getLevel(), BlockPos.containing(c.getSource().getPosition()));
        return 1;
    }

    /** A whole refinery, piped and wired, powered by two V16s (compat/create/RefineryFullDemo): needs Create and Mekanism. */
    private static int demoRefineryFull(CommandContext<CommandSourceStack> c) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create") || !net.neoforged.fml.ModList.get().isLoaded("mekanism")) {
            c.getSource().sendFailure(Component.translatable("command.mekanismdieselgenerators.demo_refinery.mekanism"));
            return 0;
        }
        int failed = com.jambonbeurre78.mdg.compat.create.RefineryFullDemo.build(c.getSource().getLevel(), BlockPos.containing(c.getSource().getPosition()));
        c.getSource().sendSuccess(() -> Component.literal(failed == 0 ? "Refinery built: every stream piped, every machine wired"
                : "Refinery built, " + failed + " connection(s) could not be routed (see the log)"), true);
        return 1;
    }

    /** The 15 refinery units in a row with their motors (compat/create/RefineryUnitsDemo): needs Create. */
    private static int demoRefineryUnits(CommandContext<CommandSourceStack> c) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) return 0;
        int n = com.jambonbeurre78.mdg.compat.create.RefineryUnitsDemo.build(c.getSource().getLevel(), BlockPos.containing(c.getSource().getPosition()));
        c.getSource().sendSuccess(() -> Component.literal(n + " refinery units"), true);
        return n;
    }

    /** The self-sufficient diesel chain (RefineryDemo): needs Mekanism (pipes, cables, tanks, upgrades). */
    private static int demoRefinery(CommandContext<CommandSourceStack> c) {
        if (!net.neoforged.fml.ModList.get().isLoaded("mekanism")) {
            c.getSource().sendFailure(Component.translatable("command.mekanismdieselgenerators.demo_refinery.mekanism"));
            return 0;
        }
        int share = Math.round(100 * RefineryDemo.build(c.getSource().getLevel(), BlockPos.containing(c.getSource().getPosition())));
        c.getSource().sendSuccess(() -> Component.translatable("command.mekanismdieselgenerators.demo_refinery", share), true);
        return 1;
    }

    private static Direction look(CommandSourceStack s) {
        return s.getEntity() != null ? s.getEntity().getDirection() : Direction.NORTH;
    }

    // ------------------------------------------------------------------ community engines (data packs)

    /** Lists the community engines loaded from the data packs, and the errors of the ones that failed. */
    private static int spawnPylon(CommandContext<CommandSourceStack> c, String name) {
        CommandSourceStack s = c.getSource();
        net.minecraft.core.Direction dir = s.getEntity() == null ? net.minecraft.core.Direction.EAST : s.getEntity().getDirection();
        BlockPos at = BlockPos.containing(s.getPosition()).relative(dir, 8);
        if (com.jambonbeurre78.mdg.hv.HvLine.placePylon(s.getLevel(), name, at, dir) == null) {
            s.sendFailure(Component.literal("Pylon template missing"));
            return 0;
        }
        s.sendSuccess(() -> Component.translatable("command.mekanismdieselgenerators.spawned", "Pylon"), true);
        return 1;
    }

    private static int spawnHvLine(CommandContext<CommandSourceStack> c, int length, boolean xl) {
        CommandSourceStack s = c.getSource();
        net.minecraft.core.Direction dir = s.getEntity() == null ? net.minecraft.core.Direction.EAST : s.getEntity().getDirection();
        BlockPos at = BlockPos.containing(s.getPosition()).relative(dir, 8);
        if (com.jambonbeurre78.mdg.hv.HvLine.buildLine(s.getLevel(), at, dir, length, true, false, xl) == null) {
            s.sendFailure(Component.literal("HV line templates missing"));
            return 0;
        }
        s.sendSuccess(() -> Component.translatable("command.mekanismdieselgenerators.spawned", "HV line"), true);
        return 1;
    }

    private static int spawnOffshore(CommandContext<CommandSourceStack> c, boolean red) {
        CommandSourceStack s = c.getSource();
        BlockPos at = BlockPos.containing(s.getPosition());
        int n = com.jambonbeurre78.mdg.offshore.OffshorePlatformStructure.spawn(s.getLevel(), at, red);
        s.sendSuccess(() -> Component.translatable("command.mekanismdieselgenerators.spawned", "Offshore platform"), true);
        if (!com.jambonbeurre78.mdg.offshore.OffshorePlatformStructure.hasOil(s.getLevel(), at))
            s.sendFailure(Component.translatable("command.mekanismdieselgenerators.offshore_no_oil"));
        return n;
    }

    private static int spawnRefinerySite(CommandContext<CommandSourceStack> c, boolean noBus) {
        CommandSourceStack s = c.getSource();
        BlockPos at = BlockPos.containing(s.getPosition()).below();
        BlockPos origin = at.offset(-com.jambonbeurre78.mdg.refinery.RefinerySiteStructure.sizeX() / 2, 0,
                -com.jambonbeurre78.mdg.refinery.RefinerySiteStructure.sizeZ() / 2);
        com.jambonbeurre78.mdg.refinery.RefinerySiteMachines.noBus = noBus;
        int n;
        try {
            n = com.jambonbeurre78.mdg.refinery.RefinerySiteStructure.placeAll(s.getLevel(), origin);
        } finally {
            com.jambonbeurre78.mdg.refinery.RefinerySiteMachines.noBus = false;
        }
        s.sendSuccess(() -> Component.translatable("command.mekanismdieselgenerators.spawned", "Refinery site"), true);
        // where the site is (its min corner at the ground layer: the frame to give hand corrections in) and where the
        // crude goes in: the pig receiver's inlet flange (pipe the crude into the block in front of it)
        BlockPos inlet = null;
        for (var slot : com.jambonbeurre78.mdg.refinery.RefinerySiteMachines.site().slots()) {
            if (!slot.id().equals("ofs_pig_launcher")) continue;
            MachineType t = MachineType.byId(slot.id());
            if (t == null) break;
            var port = com.jambonbeurre78.mdg.genset.MachineData.get(t).ports.get(0);
            BlockPos block = com.jambonbeurre78.mdg.genset.Multiblock.toWorld(origin.offset(slot.origin()), slot.facing(), port.local());
            inlet = block.relative(com.jambonbeurre78.mdg.genset.Multiblock.toWorld(slot.facing(), port.face()));
        }
        BlockPos in = inlet;
        s.sendSuccess(() -> Component.translatable("command.mekanismdieselgenerators.refinery_origin",
                origin.getX() + " " + origin.getY() + " " + origin.getZ(),
                in == null ? "-" : in.getX() + " " + in.getY() + " " + in.getZ()), false);
        return n;
    }

    /** The hillside power station: on the nearest slope round you that the world generation would take (a 64 block search),
     *  or with `here` (or when none fits) with its foot at your feet and uphill where you look. */
    /** How far round the player /mdg spawn hill_plant looks for a slope the world generation would take. */
    private static final int SEARCH = 96;

    private static int spawnHillPlant(CommandContext<CommandSourceStack> c, boolean here) {
        CommandSourceStack s = c.getSource();
        net.minecraft.server.level.ServerLevel level = s.getLevel();
        BlockPos at = BlockPos.containing(s.getPosition());
        com.jambonbeurre78.mdg.hillplant.HillPlantLayout layout = null;
        if (!here) {
            var terrain = com.jambonbeurre78.mdg.hillplant.HillPlantStructure.terrain(level);
            double best = Double.MAX_VALUE;
            int[] before = com.jambonbeurre78.mdg.hillplant.HillPlantStructure.rejections();
            for (int dx = -SEARCH; dx <= SEARCH; dx += 8)
                for (int dz = -SEARCH; dz <= SEARCH; dz += 8) {
                    var l = com.jambonbeurre78.mdg.hillplant.HillPlantStructure.fit(terrain, at.getX() + dx, at.getZ() + dz);
                    if (l != null && dx * dx + dz * dz < best) { best = dx * dx + dz * dz; layout = l; }
                }
            if (layout == null) {
                // why: what refused most of the spots tried
                int[] after = com.jambonbeurre78.mdg.hillplant.HillPlantStructure.rejections();
                String[] keys = {"biome", "slope", "foot", "top", "terraces"};
                int worst = 0;
                for (int i = 1; i < keys.length; i++) if (after[i] - before[i] > after[worst] - before[worst]) worst = i;
                String why = keys[worst];
                s.sendFailure(Component.translatable("command.mekanismdieselgenerators.hill_plant.unsuitable", SEARCH,
                        Component.translatable("command.mekanismdieselgenerators.hill_plant.why." + why),
                        com.jambonbeurre78.mdg.hillplant.HillPlantStructure.MIN_SLOPE_RISE, com.jambonbeurre78.mdg.hillplant.HillPlantStructure.MAX_SLOPE_RISE,
                        2 * com.jambonbeurre78.mdg.hillplant.HillPlantStructure.PROBE));
                return 0;
            }
        }
        boolean forced = layout == null;
        if (forced) {
            var facing = net.minecraft.core.Direction.fromYRot(s.getRotation().y);     // where you look (execute ... rotated too)
            net.minecraft.world.level.block.Rotation rot = switch (facing) {
                case EAST -> net.minecraft.world.level.block.Rotation.CLOCKWISE_90;
                case SOUTH -> net.minecraft.world.level.block.Rotation.CLOCKWISE_180;
                case WEST -> net.minecraft.world.level.block.Rotation.COUNTERCLOCKWISE_90;
                default -> net.minecraft.world.level.block.Rotation.NONE;
            };
            // the valve station (the fuel inlet's column) at your feet
            var hd = com.jambonbeurre78.mdg.hillplant.HillPlantData.get();
            BlockPos r = new BlockPos(hd.inlet[0] - com.jambonbeurre78.mdg.hillplant.HillPlantLayout.REF_X, 0, hd.inlet[2] - com.jambonbeurre78.mdg.hillplant.HillPlantLayout.REF_Z).rotate(rot);
            int cx = at.getX() - r.getX(), cz = at.getZ() - r.getZ();
            layout = com.jambonbeurre78.mdg.hillplant.HillPlantSolver.solve(com.jambonbeurre78.mdg.hillplant.HillPlantStructure.terrain(level), cx, cz, rot, true);
            if (layout == null) { s.sendFailure(Component.translatable("command.mekanismdieselgenerators.hill_plant.no_room")); return 0; }
        }
        var piece = com.jambonbeurre78.mdg.hillplant.HillPlantStructure.placeAll(level, layout);
        for (var pm : piece.placedMachines())
            com.jambonbeurre78.mdg.MDG.LOGGER.info("hill plant {} controller at {}", pm.type().id(), com.jambonbeurre78.mdg.genset.Multiblock.toWorld(pm.origin(), pm.facing(),
                    com.jambonbeurre78.mdg.genset.MachineData.get(pm.type()).controller).toShortString());
        com.jambonbeurre78.mdg.MDG.LOGGER.info("hill plant flue stacks {}, step-up transformer at {}", piece.flueStacks(level), piece.transformer().origin().toShortString());
        var l = layout;
        BlockPos in = piece.inlet();
        if (forced) s.sendSuccess(() -> Component.translatable("command.mekanismdieselgenerators.hill_plant.forced"), false);
        s.sendSuccess(() -> Component.translatable("command.mekanismdieselgenerators.spawned", "Hillside power station"), true);
        s.sendSuccess(() -> Component.translatable("command.mekanismdieselgenerators.hill_plant",
                l.cx() + " " + l.top() + " " + l.cz(), l.top() - l.foot(), l.dir(net.minecraft.core.Direction.NORTH).getName(),
                in.getX() + " " + in.getY() + " " + in.getZ()), false);
        return 1;
    }

    private static int listEngines(CommandContext<CommandSourceStack> c) {
        var all = com.jambonbeurre78.mdg.community.EngineDefs.all(false);
        String ids = all.isEmpty() ? "-" : String.join(", ", all.keySet().stream().map(Object::toString).toList());
        c.getSource().sendSuccess(() -> Component.translatable("command.mekanismdieselgenerators.engines", all.size(), ids), false);
        for (String e : com.jambonbeurre78.mdg.community.EngineDefs.errors())
            c.getSource().sendFailure(Component.translatable("command.mekanismdieselgenerators.engines.error", e));
        return all.size();
    }

    /** A community engine 3 blocks in front of you, its front (z = 0 side) towards you. */
    private static int spawnCommunity(CommandContext<CommandSourceStack> c) {
        CommandSourceStack s = c.getSource();
        var id = net.minecraft.commands.arguments.ResourceLocationArgument.getId(c, "id");
        var def = com.jambonbeurre78.mdg.community.EngineDefs.get(false, id);
        if (def == null) {
            s.sendFailure(Component.translatable("block.mekanismdieselgenerators.community_engine.unknown", id.toString()));
            return 0;
        }
        Direction look = look(s);
        Direction facing = look.getOpposite();
        BlockPos front = BlockPos.containing(s.getPosition()).relative(look, 3);
        BlockPos main = front.subtract(def.anchor().rotate(Multiblock.rotation(facing)));
        com.jambonbeurre78.mdg.community.CommunityEngineBlock.place(s.getLevel(), main, facing, def, -1);
        s.sendSuccess(() -> Component.translatable("command.mekanismdieselgenerators.spawned", def.name()), true);
        return 1;
    }

    // ------------------------------------------------------------------ gensets

    private static int spawnGenset(CommandContext<CommandSourceStack> c, MachineType type, boolean formed) {
        CommandSourceStack s = c.getSource();
        ServerLevel level = s.getLevel();
        Direction look = look(s);
        // radiator side towards the player, the machine extends away from them
        Direction facing = look.getOpposite();
        MachineData data = MachineData.get(type);
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE;
        for (MachineData.Cell cell : data.cells) {
            minX = Math.min(minX, cell.local().getX());
            maxX = Math.max(maxX, cell.local().getX());
        }
        BlockPos base = BlockPos.containing(s.getPosition()).relative(look, 3);
        // centre the width on the player
        BlockPos origin = base.subtract(new BlockPos((minX + maxX) / 2, 0, 0).rotate(Multiblock.rotation(facing)));
        for (MachineData.Cell cell : data.cells) {
            level.setBlock(Multiblock.toWorld(origin, facing, cell.local()),
                    ModBlocks.constructionState(cell.symbol()), Block.UPDATE_ALL);
        }
        if (formed && Multiblock.tryForm(level, Multiblock.toWorld(origin, facing, data.firstSolid().local()), null)) {
            addExhaust(level, origin, facing, data);
        }
        s.sendSuccess(() -> Component.translatable("command.mekanismdieselgenerators.spawned",
                Component.translatable("machine.mekanismdieselgenerators." + type.id())), true);
        return 1;
    }

    /** A fuel production machine 3 blocks in front of you (its middle), front towards you. */
    private static int spawnFuelMachine(CommandContext<CommandSourceStack> c, com.jambonbeurre78.mdg.machines.FuelMachineBlock block) {
        CommandSourceStack s = c.getSource();
        ServerLevel level = s.getLevel();
        Direction look = look(s);
        BlockPos main = BlockPos.containing(s.getPosition()).relative(look, 3);
        BlockState st = block.defaultBlockState().setValue(com.jambonbeurre78.mdg.machines.FuelMachineBlock.FACING, look.getOpposite());
        level.setBlock(main, st, Block.UPDATE_ALL);
        block.setPlacedBy(level, main, st, null, new net.minecraft.world.item.ItemStack(block));
        s.sendSuccess(() -> Component.translatable("command.mekanismdieselgenerators.spawned", block.getName()), true);
        return 1;
    }

    // ------------------------------------------------------------------ fuel (testing)

    /** The oil deposit under this chunk, and the richest chunk within the radius (in chunks) under this same land. */
    private static int oil(CommandContext<CommandSourceStack> c, int radius) {
        CommandSourceStack s = c.getSource();
        ServerLevel level = s.getLevel();
        BlockPos p = BlockPos.containing(s.getPosition());
        var basin = com.jambonbeurre78.mdg.machines.OilDeposit.basin(
                level.getBiome(new BlockPos(p.getX(), Math.max(p.getY(), level.getSeaLevel()), p.getZ())));
        float here = com.jambonbeurre78.mdg.machines.OilDeposit.richness(level, p);
        var home = new net.minecraft.world.level.ChunkPos(p);
        net.minecraft.world.level.ChunkPos best = null;
        float max = 0;
        for (int dx = -radius; dx <= radius; dx++)
            for (int dz = -radius; dz <= radius; dz++) {
                var ch = new net.minecraft.world.level.ChunkPos(home.x + dx, home.z + dz);
                // the land of that chunk from the biome source (no chunk is loaded or generated)
                var land = com.jambonbeurre78.mdg.machines.OilDeposit.basin(level.getChunkSource().getGenerator().getBiomeSource()
                        .getNoiseBiome(ch.getMiddleBlockX() >> 2, Math.max(p.getY(), level.getSeaLevel()) >> 2, ch.getMiddleBlockZ() >> 2,
                                level.getChunkSource().randomState().sampler()));
                float r = level.dimension() == net.minecraft.world.level.Level.OVERWORLD && land.equals(basin)
                        ? com.jambonbeurre78.mdg.machines.OilDeposit.richness(level, ch, basin) : 0;
                if (r > max) { max = r; best = ch; }
            }
        int pct = Math.round(here * 100), bestPct = Math.round(max * 100);
        var b = best;
        s.sendSuccess(() -> b == null ? Component.translatable("command.mekanismdieselgenerators.oil_none", pct)
                : Component.translatable("command.mekanismdieselgenerators.oil", pct, bestPct, b.getMiddleBlockX(), b.getMiddleBlockZ()), false);
        return pct;
    }

    /** Fills an engine's tanks: its own first configured fuel that is installed (else any fluid it accepts), the second fuel of a
     *  dual-fuel engine and the starter. Returns the fuel used, null when none fits. Also used by the refinery site's placement. */
    public static net.minecraft.world.level.material.Fluid fillGenset(com.jambonbeurre78.mdg.genset.GensetControllerBlockEntity g) {
        // the engine's own first configured fuel that is installed, else any fluid it accepts
        net.minecraft.world.level.material.Fluid use = null;
        var list = g.type.kind == MachineType.Kind.DIESEL ? com.jambonbeurre78.mdg.Config.FUEL_TAGS.get()
                : com.jambonbeurre78.mdg.Config.MACHINE_FUELS.get(g.type).get();
        for (String entry : list) {
            net.minecraft.world.level.material.Fluid f = resolveFluid(entry);
            if (f != null && g.isFuelFluid(f)) g.clearFuelUnless(f);
            if (f != null && g.fuelPort.fill(new net.neoforged.neoforge.fluids.FluidStack(f, 1000),
                    net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.SIMULATE) > 0) { use = f; break; }
        }
        if (use == null) {
            for (var fl : net.minecraft.core.registries.BuiltInRegistries.FLUID) {
                if (fl == net.minecraft.world.level.material.Fluids.EMPTY || !fl.isSource(fl.defaultFluidState())) continue;
                if (g.fuelPort.fill(new net.neoforged.neoforge.fluids.FluidStack(fl, 1000),
                        net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.SIMULATE) > 0) { use = fl; break; }
            }
        }
        g.fillStarter();
        if (g.type.dualFuel()) g.gasPort.fill(new net.neoforged.neoforge.fluids.FluidStack(
                com.jambonbeurre78.mdg.registry.ModFluids.METHANE.get(), 1_000_000),
                net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);

        if (use != null) {
            g.fuelPort.fill(new net.neoforged.neoforge.fluids.FluidStack(use, 1_000_000),
                    net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
        }
        return use;
    }

    /** Fills the fuel tank of every genset within 48 blocks with the first accepted fuel that exists. */
    private static int fuel(CommandContext<CommandSourceStack> c) {
        CommandSourceStack s = c.getSource();
        ServerLevel level = s.getLevel();
        BlockPos p = BlockPos.containing(s.getPosition());
        int n = 0;
        java.util.Set<String> used = new java.util.TreeSet<>();
        for (int cx = (p.getX() - 48) >> 4; cx <= (p.getX() + 48) >> 4; cx++) {
            for (int cz = (p.getZ() - 48) >> 4; cz <= (p.getZ() + 48) >> 4; cz++) {
                for (var be : level.getChunk(cx, cz).getBlockEntities().values()) {
                    if (be instanceof com.jambonbeurre78.mdg.machines.PortableGensetBlockEntity pg && pg.fillWithAnyFuel()) n++;
                    // small motors (Create compat): their own energy buffer, filled through the energy capability
                    if (be.getType() == net.minecraft.core.registries.BuiltInRegistries.BLOCK_ENTITY_TYPE.get(com.jambonbeurre78.mdg.MDG.id("small_motor"))) {
                        var cap = level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.EnergyStorage.BLOCK, be.getBlockPos(), null);
                        if (cap != null && cap.receiveEnergy(Integer.MAX_VALUE, false) > 0) n++;
                    }
                    if (be instanceof com.jambonbeurre78.mdg.machines.FuelMachineBlockEntity fm) {
                        fm.demoFill();
                        n++;
                    }
                    if (be instanceof com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity pr) {
                        pr.demoFill();
                        n++;
                    }
                    if (be instanceof com.jambonbeurre78.mdg.genset.GensetControllerBlockEntity g) {
                        net.minecraft.world.level.material.Fluid use = fillGenset(g);
                        if (use != null) {
                            used.add(new net.neoforged.neoforge.fluids.FluidStack(use, 1).getHoverName().getString());
                            n++;
                        }
                    }
                }
            }
        }
        int count = n;
        if (n == 0) {
            s.sendFailure(Component.translatable("command.mekanismdieselgenerators.no_fuel"));
            return 0;
        }
        if (used.isEmpty()) {
            s.sendSuccess(() -> Component.translatable("command.mekanismdieselgenerators.filled", count), true);
            return n;
        }
        String names = String.join(", ", used);
        s.sendSuccess(() -> Component.translatable("command.mekanismdieselgenerators.fueled", count, names), true);
        return n;
    }

    /** A source fluid for a config entry ("#tag" or "mod:fluid"), or null if none is installed. */
    @javax.annotation.Nullable
    private static net.minecraft.world.level.material.Fluid resolveFluid(String entry) {
        if (entry.startsWith("#")) {
            var rl = net.minecraft.resources.ResourceLocation.tryParse(entry.substring(1));
            if (rl == null) return null;
            var tag = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.FLUID, rl);
            for (var h : net.minecraft.core.registries.BuiltInRegistries.FLUID.getTagOrEmpty(tag)) {
                if (h.value().isSource(h.value().defaultFluidState())) return h.value();
            }
            return null;
        }
        var rl = net.minecraft.resources.ResourceLocation.tryParse(entry);
        if (rl == null || !net.minecraft.core.registries.BuiltInRegistries.FLUID.containsKey(rl)) return null;
        var f = net.minecraft.core.registries.BuiltInRegistries.FLUID.get(rl);
        return f.isSource(f.defaultFluidState()) ? f : null;
    }

    /** /mdg start | stop [radius]: every engine whose controller is within the radius (48 blocks by default). */
    private static int startStop(CommandContext<CommandSourceStack> c, boolean on, int radius) {
        CommandSourceStack s = c.getSource();
        ServerLevel level = s.getLevel();
        BlockPos p = BlockPos.containing(s.getPosition());
        int n = 0;
        for (int cx = (p.getX() - 48) >> 4; cx <= (p.getX() + 48) >> 4; cx++) {
            for (int cz = (p.getZ() - 48) >> 4; cz <= (p.getZ() + 48) >> 4; cz++) {
                for (var be : level.getChunk(cx, cz).getBlockEntities().values()) {
                    if (be instanceof com.jambonbeurre78.mdg.genset.GensetControllerBlockEntity g
                            && be.getBlockPos().distSqr(p) <= (double) radius * radius) {
                        g.setManual(on);
                        n++;
                    }
                    // motors: their supply is cut, they run down
                    if (!on && be instanceof com.jambonbeurre78.mdg.process.Drainable d
                            && be.getBlockPos().distSqr(p) <= (double) radius * radius) {
                        d.drain();
                        n++;
                    }
                }
            }
        }
        int count = n;
        s.sendSuccess(() -> Component.translatable(on ? "command.mekanismdieselgenerators.started" : "command.mekanismdieselgenerators.stopped", count), true);
        return n;
    }

    // ------------------------------------------------------------------ showcase

    private static int along(BlockPos p, Direction d) {
        return p.getX() * d.getStepX() + p.getZ() * d.getStepZ();
    }

    /**
     * Places a genset so that, along "right", it starts at cursor and, along "look", it starts at
     * front. Returns the next free position along "right".
     */
    private static int placeGenset(ServerLevel level, MachineType type, Direction look, BlockPos base, int cursor, int front) {
        Direction right = look.getClockWise();
        Direction facing = look.getOpposite();
        MachineData data = MachineData.get(type);
        int minR = Integer.MAX_VALUE, maxR = Integer.MIN_VALUE, minL = Integer.MAX_VALUE;
        for (MachineData.Cell c : data.cells) {
            BlockPos w = Multiblock.toWorld(BlockPos.ZERO, facing, c.local());
            minR = Math.min(minR, along(w, right));
            maxR = Math.max(maxR, along(w, right));
            minL = Math.min(minL, along(w, look));
        }
        BlockPos origin = base.relative(right, cursor - minR).relative(look, front - minL);
        for (MachineData.Cell c : data.cells) {
            level.setBlock(Multiblock.toWorld(origin, facing, c.local()),
                    ModBlocks.constructionState(c.symbol()), Block.UPDATE_ALL);
        }
        Multiblock.tryForm(level, Multiblock.toWorld(origin, facing, data.firstSolid().local()), null);
        // a load bank on the FE port, at 100 %
        for (MachineData.Port port : data.ports) {
            if (port.kind() != MachineData.PortKind.FE) continue;
            Direction face = Multiblock.toWorld(facing, port.face());
            BlockPos lb = Multiblock.toWorld(origin, facing, port.local()).relative(face);
            level.setBlock(lb, ModBlocks.LOAD_BANK.get().defaultBlockState().setValue(com.jambonbeurre78.mdg.loadbank.LoadBankBlock.STEP, 4), Block.UPDATE_ALL);
        }
        addExhaust(level, origin, facing, data);
        return cursor + (maxR - minR) + 4;
    }

    /** Exhaust of a formed engine: 3 pipes straight up from the outlet, then a stack in the open air. */
    private static void addExhaust(ServerLevel level, BlockPos origin, Direction facing, MachineData data) {
        if (data.outlet == null) return;
        BlockPos outlet = Multiblock.toWorld(origin, facing, data.outlet);
        for (int i = 1; i <= 3; i++) level.setBlock(outlet.above(i), ModBlocks.EXHAUST_PIPE.get().defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(outlet.above(4), ModBlocks.EXHAUST_STACK.get().defaultBlockState(), Block.UPDATE_ALL);
        for (int i = 1; i <= 4; i++) {
            BlockPos p = outlet.above(i);
            level.setBlock(p, Block.updateFromNeighbourShapes(level.getBlockState(p), level, p), Block.UPDATE_ALL);
        }
    }

    private static int showcase(CommandContext<CommandSourceStack> c) {
        CommandSourceStack s = c.getSource();
        ServerLevel level = s.getLevel();
        Direction look = look(s);
        Direction right = look.getClockWise();
        BlockPos base = BlockPos.containing(s.getPosition());
        // row of every block, 2 blocks in front of the player
        int i = 0;
        for (net.neoforged.neoforge.registries.DeferredItem<? extends net.minecraft.world.item.Item> item : com.jambonbeurre78.mdg.registry.ModItems.TAB) {
            if (!(item.get() instanceof net.minecraft.world.item.BlockItem bi)) continue;
            BlockPos bp = base.relative(look, 2).relative(right, 2 * i++);
            BlockState bs = bi.getBlock().defaultBlockState();
            if (bs.hasProperty(com.jambonbeurre78.mdg.machines.FacingMachineBlock.FACING)) {
                bs = bs.setValue(com.jambonbeurre78.mdg.machines.FacingMachineBlock.FACING, look.getOpposite());
            }
            level.setBlock(bp, bs, Block.UPDATE_ALL);
            // the portable genset is two blocks long
            if (bi.getBlock() instanceof com.jambonbeurre78.mdg.machines.PortableGensetBlock pg) {
                pg.setPlacedBy(level, bp, bs, null, new net.minecraft.world.item.ItemStack(pg));
            }
        }
        // every engine, then the tower
        int cursor = 0;
        for (MachineType type : new MachineType[]{MachineType.GENSET6, MachineType.GENSET8, MachineType.GENSET12, MachineType.GENSET,
                MachineType.PETROL3, MachineType.PETROL4, MachineType.PETROL6, MachineType.PETROL8, MachineType.HELI, MachineType.TURBINE, MachineType.MARINE6, MachineType.W50,
                MachineType.TDI, MachineType.PETROLUNIT, MachineType.DIGESTER, MachineType.COOLTOWER}) {
            if (type.hasDriveEnd() && Multiblock.driveEnd == null) continue;     // needs Create
            cursor = placeGenset(level, type, look, base, cursor, 5);
        }
        double rb = 6.5;
        int r = (int) Math.ceil(rb) + 3;
        BlockPos center = base.relative(right, cursor + r).relative(look, 5 + r);
        build(level, center, rb, 3.8, 20, look.getOpposite());
        BlockPos ctrl = controllerPos(level, center, look.getOpposite());
        if (ctrl != null && level.getBlockEntity(ctrl) instanceof CoolingTowerControllerBlockEntity be) be.validate(null);
        s.sendSuccess(() -> Component.translatable("command.mekanismdieselgenerators.showcase"), true);
        return 1;
    }

    // ------------------------------------------------------------------ cooling tower

    private static int spawnTower(CommandContext<CommandSourceStack> c, double rb, double rw, int levels) {
        if (rw <= 0) rw = Math.max(1.5, rb * 0.56);
        if (levels <= 0) levels = (int) Math.round(rb * 3.3);
        if (rw >= rb) rw = rb - 0.5;
        CommandSourceStack s = c.getSource();
        ServerLevel level = s.getLevel();
        Direction look = look(s);
        int reach = (int) Math.ceil(rb) + 2;
        BlockPos center = BlockPos.containing(s.getPosition()).relative(look, reach + 3);
        build(level, center, rb, rw, levels, look.getOpposite());
        BlockPos ctrl = controllerPos(level, center, look.getOpposite());
        if (ctrl != null && level.getBlockEntity(ctrl) instanceof CoolingTowerControllerBlockEntity be) be.validate(null);
        int lv = levels;
        s.sendSuccess(() -> Component.translatable("command.mekanismdieselgenerators.tower", lv), true);
        return 1;
    }

    /** Hyperboloid: r(h) = waist * sqrt(1 + ((h - hw) / k)^2), waist at 78 % of the height. */
    public static void build(ServerLevel level, BlockPos center, double rb, double rw, int levels, Direction front) {
        double hw = 0.78 * levels;
        double k = hw / Math.sqrt(Math.max(1e-6, (rb / rw) * (rb / rw) - 1));
        int span = (int) Math.ceil(rb + 3);
        BlockState casing = ModBlocks.COOLING_TOWER_CASING.get().defaultBlockState();
        BlockState louver = ModBlocks.COOLING_TOWER_LOUVER.get().defaultBlockState();
        BlockState fill = ModBlocks.COOLING_TOWER_FILL.get().defaultBlockState();
        BlockState air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        double r0 = rw * Math.sqrt(1 + (hw / k) * (hw / k));
        // basin floor
        for (int x = -span; x <= span; x++) for (int z = -span; z <= span; z++) {
            if (Math.hypot(x, z) < r0 + 1.5) level.setBlock(center.offset(x, 0, z), casing, Block.UPDATE_CLIENTS);
        }
        for (int y = 1; y <= levels; y++) {
            double r = rw * Math.sqrt(1 + ((y - 1 - hw) / k) * ((y - 1 - hw) / k));
            Set<Long> inner = new HashSet<>();
            for (int x = -span; x <= span; x++) for (int z = -span; z <= span; z++) {
                if (Math.hypot(x, z) < r) inner.add(BlockPos.asLong(x, 0, z));
            }
            for (int x = -span - 1; x <= span + 1; x++) for (int z = -span - 1; z <= span + 1; z++) {
                BlockPos p = center.offset(x, y, z);
                if (inner.contains(BlockPos.asLong(x, 0, z))) {
                    level.setBlock(p, y == 2 && Math.hypot(x, z) < r - 0.5 ? fill : air, Block.UPDATE_CLIENTS);
                    continue;
                }
                boolean wall = false;
                for (int dx = -1; dx <= 1 && !wall; dx++) for (int dz = -1; dz <= 1 && !wall; dz++) {
                    wall = inner.contains(BlockPos.asLong(x + dx, 0, z + dz));
                }
                if (!wall) continue;
                boolean column = y == 2 && Math.floorMod((int) Math.round(Math.atan2(z, x) / (2 * Math.PI) * 24), 3) == 0;
                level.setBlock(p, y <= 2 && !column ? louver : casing, Block.UPDATE_CLIENTS);
            }
        }
        // controller on the side facing the player, valves on the two sides
        Map<Direction, BlockState> special = new HashMap<>();
        special.put(front, ModBlocks.COOLING_TOWER_CONTROLLER.get().defaultBlockState().setValue(CoolingTowerControllerBlock.FACING, front));
        special.put(front.getClockWise(), ModBlocks.COOLING_TOWER_VALVE.get().defaultBlockState());
        special.put(front.getCounterClockWise(), ModBlocks.COOLING_TOWER_VALVE.get().defaultBlockState().setValue(CoolingTowerValveBlock.OUTPUT, true));
        for (Map.Entry<Direction, BlockState> e : special.entrySet()) {
            BlockPos w = wallAt(level, center.above(), e.getKey());
            if (w != null) level.setBlock(w, e.getValue(), Block.UPDATE_ALL);
        }
    }

    /** First shell block from the centre of level 1 towards dir. */
    private static BlockPos wallAt(ServerLevel level, BlockPos start, Direction dir) {
        BlockPos p = start;
        for (int i = 0; i < 40; i++) {
            p = p.relative(dir);
            BlockState st = level.getBlockState(p);
            if (st.is(ModBlocks.COOLING_TOWER_CASING.get()) || st.is(ModBlocks.COOLING_TOWER_LOUVER.get())) return p;
        }
        return null;
    }

    private static BlockPos controllerPos(ServerLevel level, BlockPos center, Direction front) {
        BlockPos p = center.above();
        for (int i = 0; i < 40; i++) {
            p = p.relative(front);
            if (level.getBlockState(p).is(ModBlocks.COOLING_TOWER_CONTROLLER.get())) return p;
        }
        return null;
    }
}

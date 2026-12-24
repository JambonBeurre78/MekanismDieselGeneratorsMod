package com.jambonbeurre78.mdg.compat.ponder;

import com.jambonbeurre78.mdg.genset.FormedPartBlock;
import com.jambonbeurre78.mdg.genset.MachineData;
import com.jambonbeurre78.mdg.genset.MachineType;
import com.jambonbeurre78.mdg.registry.ModBlocks;
import com.jambonbeurre78.mdg.registry.ModItems;
import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/** Scenes; schematics in assets/<modid>/ponder/ (tools/gen_ponder_schematics.py, same offsets). */
public final class MdgPonderScenes {
    private MdgPonderScenes() {}

    private static final String[] NAMES = {"genset", "V16 diesel genset", "genset12", "V12 diesel genset",
            "genset8", "V8 diesel genset", "genset6", "Inline-6 diesel genset", "petrol8", "petrol V8 twin-turbo genset",
            "petrol6", "petrol V6 twin-turbo genset", "petrol4", "petrol I4 twin-turbo genset", "petrol3", "compact petrol genset",
            "petrolunit", "petrol power unit",
            "heli", "turboshaft genset", "turbine", "gas turbine genset", "marine6", "marine two-stroke genset",
            "digester", "anaerobic digester", "cooltower", "small cooling tower", "motor", "three-phase motor",
            "motor_m", "medium three-phase motor", "motor_xl", "synchronous motor", "tdi", "1.9 TDI power unit",
            "separator", "centrifugal separator", "lube_separator", "lube oil separator",
            "fuel_purifier", "heavy fuel purifier", "fuel_booster", "fuel booster module",
            "radiator", "air cooler",
            "furnace", "crude furnace",
            "column", "distillation column",
            "vacuum_column", "vacuum column",
            "vacuum_pump", "vacuum pump",
            "flare", "flare",
            "coker", "delayed coker",
            "hydrotreater", "hydrotreater",
            "reformer", "catalytic reformer",
            "recycle_compressor", "recycle compressor",
            "claus", "claus unit",
            "storage_tank", "storage tank",
            "blending", "blending unit",
            "fcc", "catalytic cracker"};

    private static String name(MachineType type) {
        for (int i = 0; i < NAMES.length; i += 2) if (NAMES[i].equals(type.id())) return NAMES[i + 1];
        return type.id();
    }

    public static void genset(SceneBuilder scene, SceneBuildingUtil util, MachineType type) {
        MachineData data = MachineData.get(type);
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE, maxY = 0;
        for (MachineData.Cell c : data.cells) {
            minX = Math.min(minX, c.local().getX());
            minZ = Math.min(minZ, c.local().getZ());
            maxX = Math.max(maxX, c.local().getX());
            maxZ = Math.max(maxZ, c.local().getZ());
            maxY = Math.max(maxY, c.local().getY() + 1);
        }
        int spanX = maxX - minX + 1, spanZ = maxZ - minZ + 1;
        int size = Math.max(spanX, spanZ) + 2;
        // same offsets as tools/gen_ponder_schematics.py: the machine is centred on the plate
        BlockPos off = new BlockPos((size - spanX) / 2 - minX, 1, (size - spanZ) / 2 - minZ);
        scene.title(type.id(), "Building the " + name(type));
        scene.configureBasePlate(0, 0, size);
        if (size >= 20) scene.scaleSceneView(0.4f);
        else if (size >= 15) scene.scaleSceneView(0.6f);
        else if (size >= 11) scene.scaleSceneView(0.8f);
        else if (data.outlet != null && maxY + 6 > size) scene.scaleSceneView(0.75f);   // tall and small: room for the stack
        boolean big = size >= 15;
        scene.showBasePlate();
        scene.idle(10);
        BlockPos ctrl = data.controller.offset(off);
        scene.overlay().showText(60).sharedText("build").pointAt(util.vector().topOf(ctrl)).placeNearTarget().attachKeyFrame();
        scene.idle(20);
        // one step per layer (a key frame each, so the timeline jumps from layer to layer): the layer appears, its cells
        // are outlined and the text lists how many of each block it takes
        for (int y = 1; y <= maxY; y++) {
            scene.world().showSection(util.select().layer(y), Direction.DOWN);
            java.util.LinkedHashMap<Character, Integer> counts = new java.util.LinkedHashMap<>();
            net.createmod.ponder.api.scene.Selection cells = null;
            BlockPos any = null;
            for (MachineData.Cell c : data.cells) {
                if (c.local().getY() + 1 != y || c.symbol() == '_') continue;   // '_': stays air, formed later
                counts.merge(c.symbol(), 1, Integer::sum);
                BlockPos p = c.local().offset(off);
                cells = cells == null ? util.select().position(p) : cells.add(util.select().position(p));
                if (any == null || com.jambonbeurre78.mdg.genset.ControllerCategory.isController(c.symbol()) || c.symbol() == 'L') any = p;
            }
            scene.idle(10);
            if (any == null) continue;
            StringBuilder names = new StringBuilder();
            for (var e : counts.entrySet()) {
                if (names.length() > 0) names.append(", ");
                names.append(e.getValue()).append(" ").append(ModBlocks.construction(e.getKey()).getName().getString());
            }
            int show = big ? 70 : 90;
            scene.overlay().showOutlineWithText(cells, show).colored(PonderPalette.GREEN)
                    .sharedText("layer", y, maxY, names.toString())
                    .pointAt(util.vector().topOf(any)).placeNearTarget().attachKeyFrame();
            scene.idle(show + 10);
        }

        // ports
        for (MachineData.Port port : data.ports) {
            BlockPos p = port.local().offset(off);
            String kind = port.kind().name().toLowerCase(java.util.Locale.ROOT);
            // the marine engine has no radiator: its water ports are a must
            String key = "port_" + kind + (type.kind == MachineType.Kind.MARINE && (kind.equals("cold") || kind.equals("hot")) ? "_marine"
                    : type.isProcess() && (kind.equals("cold") || kind.equals("hot")) ? "_tower" : "");
            PonderPalette color = switch (port.kind()) {
                case FUEL -> PonderPalette.INPUT;
                case FE -> PonderPalette.OUTPUT;
                case COLD -> PonderPalette.BLUE;
                case HOT -> PonderPalette.RED;
                case STEAM -> PonderPalette.WHITE;
                case ITEM, FLUID, FEIN, OIL -> PonderPalette.INPUT;
                case GASOUT -> PonderPalette.OUTPUT;
                default -> PonderPalette.GREEN;
            };
            scene.overlay().showOutlineWithText(util.select().position(p), 60).colored(color).sharedText(key)
                    .pointAt(util.vector().blockSurface(p, port.face())).placeNearTarget();
            scene.idle(70);
        }

        // wrench
        scene.overlay().showControls(util.vector().topOf(ctrl), Pointing.DOWN, 40).rightClick()
                .withItem(new ItemStack(ModItems.WRENCH.get()));
        scene.overlay().showText(50).sharedText("wrench").pointAt(util.vector().topOf(ctrl)).placeNearTarget().attachKeyFrame();
        scene.idle(30);
        for (MachineData.Cell c : data.cells) {
            FormedPartBlock part = ModBlocks.part(type, c.module());
            BlockState st = part.defaultBlockState().setValue(part.cellProperty(), c.index())
                    .setValue(FormedPartBlock.FACING, Direction.NORTH);
            // the motor's drive end becomes Create's kinetic block
            if (c.symbol() == com.jambonbeurre78.mdg.genset.Multiblock.DRIVE_END && com.jambonbeurre78.mdg.genset.Multiblock.driveEnd != null)
                st = com.jambonbeurre78.mdg.genset.Multiblock.driveEnd.apply(data.type, Direction.NORTH);
            scene.world().setBlock(c.local().offset(off), st, true);
        }
        scene.effects().indicateSuccess(ctrl);
        scene.idle(30);
        scene.overlay().showText(70).sharedText("formed").pointAt(util.vector().topOf(ctrl)).placeNearTarget();
        scene.idle(80);
        scene.overlay().showText(90).sharedText("about_" + type.id()).pointAt(util.vector().topOf(ctrl)).placeNearTarget().attachKeyFrame();
        scene.idle(100);

        if (type.shaftOutput()) shaftOutput(scene, util, data, off);

        if (data.outlet == null) {   // process machines: no engine, no exhaust
            scene.markAsFinished();
            return;
        }
        // exhaust line
        BlockPos outlet = data.outlet.offset(off);
        // the pipes and the stack are in the schematic, above the outlet, hidden until now
        scene.world().showSection(util.select().fromTo(outlet.above(), outlet.above(4)), Direction.DOWN);
        scene.idle(20);
        scene.overlay().showText(80).sharedText("exhaust").pointAt(util.vector().topOf(outlet.above(4))).placeNearTarget().attachKeyFrame();
        scene.idle(90);

        // start: redstone on the panel, smoke at the stack
        scene.overlay().showControls(util.vector().topOf(ctrl), Pointing.DOWN, 40).rightClick();
        scene.effects().indicateRedstone(ctrl);
        scene.overlay().showText(80).sharedText("start").pointAt(util.vector().topOf(ctrl)).placeNearTarget().attachKeyFrame();
        scene.world().modifyBlock(outlet.above(4), s -> s.setValue(com.jambonbeurre78.mdg.exhaust.ExhaustStackBlock.SMOKE, 4), false);
        scene.idle(20);
        scene.effects().emitParticles(util.vector().topOf(outlet.above(4)),
                scene.effects().simpleParticleEmitter(net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE, new net.minecraft.world.phys.Vec3(0, 0.08, 0)), 1.5f, 90);
        scene.idle(100);
        if (data.ports.stream().anyMatch(p -> p.kind() == MachineData.PortKind.FE)) {
            scene.overlay().showText(90).sharedText(type.airStart() ? "starter_air_only" : type == MachineType.MARINE6 ? "starter_air" : "starter")
                    .pointAt(util.vector().topOf(ctrl)).placeNearTarget();
            scene.idle(100);
        }

        // maintenance: oil, spare parts
        scene.overlay().showControls(util.vector().topOf(ctrl), Pointing.DOWN, 50).rightClick()
                .withItem(new ItemStack(ModItems.ENGINE_OIL.get()));
        scene.overlay().showText(90).sharedText("oil").pointAt(util.vector().topOf(ctrl)).placeNearTarget().attachKeyFrame();
        scene.idle(100);
        scene.overlay().showControls(util.vector().topOf(ctrl), Pointing.DOWN, 50).rightClick()
                .withItem(new ItemStack(type.isTurbine() ? ModItems.FUEL_PUMP.get() : ModItems.CONNECTING_ROD.get()));
        scene.overlay().showText(90).sharedText("repair").pointAt(util.vector().topOf(ctrl)).placeNearTarget();
        scene.idle(100);
        scene.markAsFinished();
    }

    /** Engines with a Create shaft instead of an FE port (TDI): the shaft on the drive end, speed and load. */
    private static void shaftOutput(SceneBuilder scene, SceneBuildingUtil util, MachineData data, BlockPos off) {
        BlockPos k = null;
        for (MachineData.Cell c : data.cells)
            if (c.symbol() == com.jambonbeurre78.mdg.genset.Multiblock.DRIVE_END) k = c.local().offset(off);
        if (k == null) return;
        BlockPos sp = k.north();
        net.minecraft.world.level.block.Block shaft = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("create", "shaft"));
        BlockState s = shaft.defaultBlockState();
        if (s.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS))
            s = s.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS, Direction.Axis.Z);
        scene.world().setBlock(sp, s, false);
        scene.world().showSection(util.select().position(sp), Direction.SOUTH);
        scene.idle(15);
        scene.overlay().showOutlineWithText(util.select().position(k), 80).colored(PonderPalette.OUTPUT).sharedText("shaft_out")
                .pointAt(util.vector().blockSurface(k, Direction.NORTH)).placeNearTarget().attachKeyFrame();
        scene.idle(90);
        scene.overlay().showControls(util.vector().blockSurface(k, Direction.NORTH), Pointing.DOWN, 40).scroll();
        scene.overlay().showText(80).sharedText("shaft_speed").pointAt(util.vector().blockSurface(k, Direction.NORTH)).placeNearTarget();
        scene.idle(90);
        scene.overlay().showText(90).sharedText("shaft_stall").pointAt(util.vector().topOf(sp)).placeNearTarget();
        scene.idle(100);
    }

    /** One block (two for the portable genset) on a small plate, with a few lines of text. */
    public static void single(SceneBuilder scene, SceneBuildingUtil util, String id, String title, String... texts) {
        scene.title(id, title);
        scene.configureBasePlate(0, 0, 5);
        scene.showBasePlate();
        scene.idle(10);
        scene.world().showSection(util.select().layer(1), Direction.DOWN);
        scene.idle(20);
        BlockPos at = new BlockPos(2, 1, 2);
        for (int i = 0; i < texts.length; i++) {
            var t = scene.overlay().showText(80).sharedText(texts[i]).pointAt(util.vector().topOf(at)).placeNearTarget();
            if (i == 0) t.attachKeyFrame();
            scene.idle(90);
        }
        scene.markAsFinished();
    }

    // positions in the cooling_tower schematic (printed by tools/gen_ponder_schematics.py)
    private static final BlockPos TOWER_CONTROLLER = new BlockPos(7, 2, 2);
    private static final BlockPos TOWER_VALVE_IN = new BlockPos(12, 2, 7);
    private static final BlockPos TOWER_VALVE_OUT = new BlockPos(2, 2, 7);
    private static final BlockPos TOWER_LOUVER = new BlockPos(4, 2, 2);
    private static final BlockPos TOWER_FILL = new BlockPos(4, 3, 5);
    private static final BlockPos TOWER_TOP = new BlockPos(7, 10, 7);

    public static void coolingTower(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("cooling_tower", "Building a cooling tower");
        scene.configureBasePlate(0, 0, 15);
        scene.scaleSceneView(0.5f);
        scene.showBasePlate();
        scene.idle(10);
        for (int y = 1; y <= 10; y++) {
            scene.world().showSection(util.select().layer(y), Direction.DOWN);
            scene.idle(8);
        }
        scene.overlay().showText(70).sharedText("tower_build").pointAt(util.vector().topOf(TOWER_CONTROLLER.above(3))).placeNearTarget().attachKeyFrame();
        scene.idle(80);
        scene.overlay().showText(60).sharedText("tower_top").pointAt(util.vector().topOf(TOWER_TOP)).placeNearTarget();
        scene.idle(70);
        scene.overlay().showOutlineWithText(util.select().position(TOWER_CONTROLLER), 60).colored(PonderPalette.GREEN)
                .sharedText("tower_controller").pointAt(util.vector().blockSurface(TOWER_CONTROLLER, Direction.NORTH)).placeNearTarget().attachKeyFrame();
        scene.idle(70);
        scene.overlay().showOutlineWithText(util.select().position(TOWER_LOUVER), 60).colored(PonderPalette.WHITE)
                .sharedText("tower_louver").pointAt(util.vector().blockSurface(TOWER_LOUVER, Direction.NORTH)).placeNearTarget();
        scene.idle(70);
        scene.overlay().showControls(util.vector().blockSurface(TOWER_VALVE_OUT, Direction.WEST), Pointing.LEFT, 40).rightClick()
                .withItem(new ItemStack(ModItems.WRENCH.get()));
        scene.overlay().showOutlineWithText(util.select().position(TOWER_VALVE_OUT), 60).colored(PonderPalette.BLUE)
                .sharedText("tower_valve_out").pointAt(util.vector().blockSurface(TOWER_VALVE_OUT, Direction.WEST)).placeNearTarget();
        scene.idle(70);
        // cut the front quarter away to show the inside
        scene.world().hideSection(util.select().fromTo(1, 2, 1, 7, 11, 6), Direction.UP);
        scene.idle(25);
        scene.overlay().showOutlineWithText(util.select().position(TOWER_FILL), 60).colored(PonderPalette.WHITE)
                .sharedText("tower_fill").pointAt(util.vector().topOf(TOWER_FILL)).placeNearTarget().attachKeyFrame();
        scene.idle(70);
        scene.overlay().showOutlineWithText(util.select().position(TOWER_VALVE_IN), 60).colored(PonderPalette.RED)
                .sharedText("tower_valve_in").pointAt(util.vector().blockSurface(TOWER_VALVE_IN, Direction.WEST)).placeNearTarget();
        scene.idle(70);
        // running: lit controller, steam plume at the mouth
        scene.world().showSection(util.select().fromTo(1, 2, 1, 7, 11, 6), Direction.DOWN);
        scene.idle(20);
        scene.world().modifyBlock(TOWER_CONTROLLER, s -> s.setValue(com.jambonbeurre78.mdg.cooling.CoolingTowerControllerBlock.ACTIVE, true), false);
        for (int dx = -2; dx <= 2; dx += 2) {
            for (int dz = -2; dz <= 2; dz += 2) {
                scene.effects().emitParticles(util.vector().topOf(TOWER_TOP.offset(dx, 0, dz)),
                        scene.effects().particleEmitterWithinBlockSpace(net.minecraft.core.particles.ParticleTypes.CLOUD, new net.minecraft.world.phys.Vec3(0, 0.15, 0)), 2f, 110);
            }
        }
        scene.effects().emitParticles(util.vector().topOf(TOWER_TOP),
                scene.effects().particleEmitterWithinBlockSpace(net.minecraft.core.particles.ParticleTypes.CAMPFIRE_COSY_SMOKE, new net.minecraft.world.phys.Vec3(0, 0.06, 0)), 1f, 110);
        scene.overlay().showText(80).sharedText("tower_run").pointAt(util.vector().topOf(TOWER_TOP)).placeNearTarget();
        scene.idle(100);
        scene.markAsFinished();
    }
}

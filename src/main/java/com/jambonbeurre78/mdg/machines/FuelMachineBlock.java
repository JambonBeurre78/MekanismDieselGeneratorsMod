package com.jambonbeurre78.mdg.machines;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jambonbeurre78.mdg.MDG;
import com.jambonbeurre78.mdg.genset.MachineData;
import com.jambonbeurre78.mdg.genset.Multiblock;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Fuel production machine in the look of Mekanism: More Machine (refinery, oil press, biodiesel reactor, engine oil
 * blender): one 3 x 3 machine placed at once. Cell 0 is the bottom middle block, the one placed, which draws the
 * machine; the other cells are taken by the same block (property CELL) and draw only what rises above two blocks.
 * Cells and their collision boxes come from data/&lt;modid&gt;/fuel_machines/&lt;id&gt;.json (tools/sync_assets.py).
 * Breaking any cell takes the whole machine down. Cell 0 holds the machine ({@link FuelMachineBlockEntity}); port
 * cells get an empty block entity so that mods which only connect to block entities see the ports.
 */
public class FuelMachineBlock extends Block implements net.minecraft.world.level.block.EntityBlock {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final int MAX_CELLS = 64;
    public static final IntegerProperty CELL = IntegerProperty.create("cell", 0, MAX_CELLS - 1);

    private final String id;
    private List<BlockPos> cells;
    private VoxelShape[][] shapes;      // [cell][facing 2D value]
    private java.util.Map<String, Integer> anim = java.util.Map.of();   // moving part groups -> y shift of their model

    public FuelMachineBlock(String id, Properties p) {
        super(p);
        this.id = id;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(CELL, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, CELL); }

    private synchronized void load() {
        if (cells != null) return;
        List<BlockPos> c = new ArrayList<>();
        List<VoxelShape[]> s = new ArrayList<>();
        String path = "/data/" + MDG.MODID + "/fuel_machines/" + id + ".json";
        try (InputStream in = FuelMachineBlock.class.getResourceAsStream(path)) {
            JsonObject json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonArray cs = json.getAsJsonArray("cells"), ss = json.getAsJsonArray("shapes");
            for (int i = 0; i < cs.size(); i++) {
                JsonArray a = cs.get(i).getAsJsonArray();
                c.add(new BlockPos(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()));
                List<int[]> boxes = new ArrayList<>();
                for (JsonElement b : ss.get(i).getAsJsonArray()) {
                    JsonArray bb = b.getAsJsonArray();
                    int[] box = new int[6];
                    for (int k = 0; k < 6; k++) box[k] = bb.get(k).getAsInt();
                    boxes.add(box);
                }
                VoxelShape[] byFacing = new VoxelShape[4];
                for (Direction f : Direction.Plane.HORIZONTAL) byFacing[f.get2DDataValue()] = MachineData.shape(boxes, f);
                s.add(byFacing);
            }
            if (json.has("anim")) {
                java.util.Map<String, Integer> a = new java.util.LinkedHashMap<>();
                for (var en : json.getAsJsonObject("anim").entrySet()) a.put(en.getKey(), en.getValue().getAsInt());
                anim = a;
            }
        } catch (Exception e) {
            throw new IllegalStateException("Missing fuel machine data " + path, e);
        }
        shapes = s.toArray(new VoxelShape[0][]);
        cells = c;
    }

    public String id() { return id; }

    /** Moving parts drawn by a renderer (models &lt;id&gt;_anim_&lt;group&gt;), with the y shift (px) of each model. */
    public java.util.Map<String, Integer> animParts() {
        load();
        return anim;
    }

    /** Whether a cell holds a port of the machine. */
    public boolean isPortCell(int cell) {
        if (cell <= 0 || cell >= cells().size()) return false;
        BlockPos c = cells().get(cell);
        for (FuelSpec.Port p : FuelSpec.of(id).ports()) if (p.cell().equals(c)) return true;
        return false;
    }

    @Nullable
    @Override
    public net.minecraft.world.level.block.entity.BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        int cell = state.getValue(CELL);
        if (cell == 0) return new FuelMachineBlockEntity(pos, state);
        return isPortCell(cell) ? new FuelPortBlockEntity(pos, state) : null;
    }

    @Nullable
    @Override
    @SuppressWarnings("unchecked")
    public <E extends net.minecraft.world.level.block.entity.BlockEntity> net.minecraft.world.level.block.entity.BlockEntityTicker<E> getTicker(
            Level level, BlockState state, net.minecraft.world.level.block.entity.BlockEntityType<E> t) {
        if (t != com.jambonbeurre78.mdg.registry.ModBlockEntities.FUEL_MACHINE.get()) return null;
        return level.isClientSide ? (l, p, s, be) -> ((FuelMachineBlockEntity) be).clientTick()
                : (l, p, s, be) -> ((FuelMachineBlockEntity) be).serverTick();
    }

    /** The machine block entity of any cell (null if its chunk is not loaded). */
    @Nullable
    public FuelMachineBlockEntity machine(Level level, BlockState state, BlockPos pos) {
        BlockPos m = mainPos(state, pos);
        if (!level.hasChunkAt(m)) return null;
        return level.getBlockEntity(m) instanceof FuelMachineBlockEntity be ? be : null;
    }

    public List<BlockPos> cells() {
        load();
        return cells;
    }

    /** World position of a cell of the machine whose bottom middle block is at main. */
    public BlockPos cellPos(BlockPos main, Direction facing, int cell) {
        return Multiblock.toWorld(main, facing, cells().get(cell));
    }

    public BlockPos mainPos(BlockState state, BlockPos pos) {
        int cell = state.getValue(CELL);
        if (cell >= cells().size()) return pos;
        return Multiblock.origin(pos, state.getValue(FACING), cells().get(cell));
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction facing = ctx.getHorizontalDirection().getOpposite();
        Level level = ctx.getLevel();
        BlockPos main = ctx.getClickedPos();
        for (int i = 1; i < cells().size(); i++) {
            BlockPos p = cellPos(main, facing, i);
            if (!level.getBlockState(p).canBeReplaced(ctx) || !level.getWorldBorder().isWithinBounds(p)
                    || level.isOutsideBuildHeight(p)) {
                if (ctx.getPlayer() != null && !level.isClientSide)
                    ctx.getPlayer().displayClientMessage(Component.translatable("message.mekanismdieselgenerators.fuel_machine.no_room"), true);
                return null;
            }
        }
        return defaultBlockState().setValue(FACING, facing).setValue(CELL, 0);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level.isClientSide) return;
        Direction facing = state.getValue(FACING);
        for (int i = 1; i < cells().size(); i++)
            level.setBlock(cellPos(pos, facing, i), state.setValue(CELL, i), Block.UPDATE_ALL);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!newState.is(this) && !level.isClientSide) {
            BlockPos main = mainPos(state, pos);
            Direction facing = state.getValue(FACING);
            if (level.getBlockEntity(main) instanceof FuelMachineBlockEntity be) be.dropContents();
            for (int i = 0; i < cells().size(); i++) {
                BlockPos p = cellPos(main, facing, i);
                if (p.equals(pos)) continue;
                BlockState s = level.getBlockState(p);
                if (s.is(this) && s.getValue(CELL) == i && s.getValue(FACING) == facing)
                    level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
            }
        }
        super.onRemove(state, level, pos, newState, moved);
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        // the machine comes back whole, whichever cell was broken
        if (!level.isClientSide && !player.isCreative() && player.hasCorrectToolForDrops(state, level, pos))
            Block.popResource(level, mainPos(state, pos), new ItemStack(this));
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) { return new ItemStack(this); }

    @Override
    protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        load();
        int cell = s.getValue(CELL);
        if (cell >= shapes.length) return Shapes.block();
        VoxelShape v = shapes[cell][s.getValue(FACING).get2DDataValue()];
        return v.isEmpty() ? Shapes.block() : v;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

    /** Full light for the blocks around: the cells must not shade each other's faces (or the screens) dark. */
    @Override
    protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) { return 1.0f; }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) { return true; }

    @Override
    protected BlockState rotate(BlockState s, Rotation r) { return s.setValue(FACING, r.rotate(s.getValue(FACING))); }

    @Override
    protected BlockState mirror(BlockState s, Mirror m) { return s.rotate(m.getRotation(s.getValue(FACING))); }

    /** Sneak + any wrench (see WrenchHandler): takes the whole machine down and gives it back as one item (its contents
     *  and upgrades drop too), like Mekanism's configurator. */
    public void dismantle(Level level, BlockPos pos, BlockState state, @Nullable Player player) {
        if (player != null && !level.mayInteract(player, pos)) return;
        BlockPos main = mainPos(state, pos);
        if (player == null || !player.isCreative()) Block.popResource(level, main, new ItemStack(this));
        level.playSound(null, pos, net.minecraft.sounds.SoundEvents.ANVIL_PLACE, net.minecraft.sounds.SoundSource.BLOCKS, 0.5f, 1.4f);
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && player instanceof net.minecraft.server.level.ServerPlayer sp) {
            FuelMachineBlockEntity be = machine(level, state, pos);
            if (be == null) return InteractionResult.PASS;
            sp.openMenu(new net.minecraft.world.SimpleMenuProvider(
                    (cid, inv, p) -> new com.jambonbeurre78.mdg.menu.FuelMachineMenu(cid, inv, be), getName()),
                    buf -> buf.writeBlockPos(be.getBlockPos()));
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.translatable("block.mekanismdieselgenerators." + id + ".desc").withStyle(ChatFormatting.GRAY));
    }
}

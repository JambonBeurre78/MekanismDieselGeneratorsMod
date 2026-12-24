package com.jambonbeurre78.mdg.genset;

import com.jambonbeurre78.mdg.exhaust.ExhaustConnectable;
import com.jambonbeurre78.mdg.registry.ModBlockEntities;
import com.jambonbeurre78.mdg.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.List;

/**
 * A formed piece of a genset: one block class per machine module, with the properties
 * CELL (index of the cell in the module, see tools/sync_assets.py) and FACING.
 * The machine (MACHINE) and module (MODULE) are carried by the block itself.
 * Its model is the pack model of the cell; cells without a model are invisible and have no collision.
 * The original construction block is given by the pattern symbol of the cell.
 */
public class FormedPartBlock extends Block implements EntityBlock, ExhaustConnectable, com.jambonbeurre78.mdg.skin.Skinnable {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    /** Passes the CELL property to createBlockStateDefinition, which runs inside the Block constructor. */
    private static final ThreadLocal<IntegerProperty> PENDING = new ThreadLocal<>();
    /** Whether the block being built is a motor part (the only ones with a skin). */
    private static final ThreadLocal<Boolean> PENDING_MOTOR = new ThreadLocal<>();

    public final MachineType type;
    public final MachineType.ModuleDef module;
    private final IntegerProperty cell;

    public FormedPartBlock(MachineType type, MachineType.ModuleDef module, Properties props) {
        super(prepare(type, module, props));
        PENDING.remove();
        PENDING_MOTOR.remove();
        this.type = type;
        this.module = module;
        this.cell = (IntegerProperty) stateDefinition.getProperty("cell");
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    private static Properties prepare(MachineType type, MachineType.ModuleDef module, Properties props) {
        PENDING_MOTOR.set(type.isMotor());
        PENDING.set(IntegerProperty.create("cell", 0, module.cellCount() - 1));
        return props;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(PENDING.get(), FACING);
        if (Boolean.TRUE.equals(PENDING_MOTOR.get())) b.add(com.jambonbeurre78.mdg.skin.SkinSet.MOTOR.property);
    }

    /** A motor: every cell takes the colour, and the controller position remembers it for the next time it is formed. */
    @Override
    public void paint(Level level, BlockPos pos, BlockState state, int skin) {
        MachineData.Cell c = cellOf(state);
        if (!type.isMotor() || c == null) return;
        Direction facing = state.getValue(FACING);
        com.jambonbeurre78.mdg.skin.Skins.paintMotor(level, type, Multiblock.origin(pos, facing, c.local()), facing, skin);
    }

    public IntegerProperty cellProperty() {
        return cell;
    }

    // ------------------------------------------------------------------ structure helpers

    @Nullable
    public MachineData.Cell cellOf(BlockState state) {
        return MachineData.get(type).cell(module.name(), state.getValue(cellProperty()));
    }

    /** World position of the controller of the structure this part belongs to. */
    @Nullable
    public BlockPos controllerPos(BlockState state, BlockPos pos) {
        MachineData.Cell c = cellOf(state);
        if (c == null) return null;
        Direction facing = state.getValue(FACING);
        BlockPos origin = Multiblock.origin(pos, facing, c.local());
        return Multiblock.toWorld(origin, facing, MachineData.get(type).controller);
    }

    @Nullable
    public GensetControllerBlockEntity controller(BlockGetter level, BlockState state, BlockPos pos) {
        BlockPos p = controllerPos(state, pos);
        // never load a chunk just to find the controller (a pipe asking a port at a chunk border)
        if (p == null || level instanceof net.minecraft.world.level.LevelReader r && !r.hasChunkAt(p)) return null;
        return level.getBlockEntity(p) instanceof GensetControllerBlockEntity be ? be : null;
    }

    /** Controller of a process machine (digester, small cooling tower), or null. */
    @Nullable
    public com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity processController(BlockGetter level, BlockState state, BlockPos pos) {
        BlockPos p = controllerPos(state, pos);
        if (p == null || level instanceof net.minecraft.world.level.LevelReader r && !r.hasChunkAt(p)) return null;
        return level.getBlockEntity(p) instanceof com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity be ? be : null;
    }

    private boolean visible(BlockState state) {
        MachineData.Cell c = cellOf(state);
        return c != null && c.hasModel();
    }

    // ------------------------------------------------------------------ block behaviour

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return visible(state) ? RenderShape.MODEL : RenderShape.INVISIBLE;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return partShape(state);
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return partShape(state);
    }

    /** A full block, or for the machines that collide like their model (marine engine: walkways, gaps), the model. */
    private VoxelShape partShape(BlockState state) {
        MachineData.Cell c = cellOf(state);
        if (c == null || !c.hasModel()) return Shapes.empty();
        VoxelShape s = MachineData.get(type).shape(c, state.getValue(FACING));
        return s == null ? Shapes.block() : s;
    }

    /** Ladders of the model: walking into one climbs it, like a vanilla ladder (the player stands outside the cell,
     * against the plate, so the cell's isLadder would never be asked). Runs on the moving side (the client for a
     * player), from Entity#move: the speed set here is the one the climb uses. */
    @Override
    protected void entityInside(BlockState state, Level level, BlockPos pos, net.minecraft.world.entity.Entity entity) {
        if (!(entity instanceof net.minecraft.world.entity.LivingEntity living) || living.isSpectator()) return;
        MachineData.Cell c = cellOf(state);
        VoxelShape ladder = c == null ? null : MachineData.get(type).ladder(c, state.getValue(FACING));
        if (ladder == null) return;
        net.minecraft.world.phys.AABB box = living.getBoundingBox().inflate(0.06, 0, 0.06).move(-pos.getX(), -pos.getY(), -pos.getZ());
        boolean touching = false;
        for (net.minecraft.world.phys.AABB part : ladder.toAabbs()) touching |= part.intersects(box);
        if (!touching) return;
        living.resetFallDistance();
        net.minecraft.world.phys.Vec3 v = living.getDeltaMovement();
        double vy = Math.max(v.y, -0.15);
        if (living.horizontalCollision) vy = 0.2;                  // pushing into the ladder: up
        else if (living.isSuppressingSlidingDownLadder() && vy < 0) vy = 0;   // sneaking: hold on
        living.setDeltaMovement(net.minecraft.util.Mth.clamp(v.x, -0.15, 0.15), vy, net.minecraft.util.Mth.clamp(v.z, -0.15, 0.15));
    }

    @Override
    protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
        return 1.0f;
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
    }

    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        MachineData.Cell c = cellOf(state);
        return c == null || c.airCell() ? List.of() : List.of(new ItemStack(ModBlocks.construction(c.symbol())));
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        MachineData.Cell c = cellOf(state);
        return c == null || c.airCell() ? ItemStack.EMPTY : new ItemStack(ModBlocks.construction(c.symbol()));
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        boolean samePart = newState.is(this) && newState.getValue(cellProperty()).equals(state.getValue(cellProperty()))
                && newState.getValue(FACING) == state.getValue(FACING);
        if (!samePart) Multiblock.disassemble(level, pos, this, state);
        super.onRemove(state, level, pos, newState, moved);
    }

    /** Oil can or replacement part in hand: serviced straight away. */
    @Override
    protected net.minecraft.world.ItemInteractionResult useItemOn(net.minecraft.world.item.ItemStack stack, BlockState state, Level level,
            BlockPos pos, Player player, net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
        if (type.isProcess() || stack.isEmpty()) return net.minecraft.world.ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        GensetControllerBlockEntity be = controller(level, state, pos);
        if (be == null || !be.maintenance().accepts(stack)) return net.minecraft.world.ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!level.isClientSide) {
            boolean part = be.maintenance().broken() != null && stack.is(be.maintenance().broken().item());
            if (be.service(stack)) {
                if (!player.getAbilities().instabuild) stack.shrink(1);
                level.playSound(null, pos, part ? net.minecraft.sounds.SoundEvents.SMITHING_TABLE_USE : net.minecraft.sounds.SoundEvents.BUCKET_EMPTY,
                        net.minecraft.sounds.SoundSource.BLOCKS, 1.0f, 1.0f);
                player.displayClientMessage(Component.translatable(part ? "message.mekanismdieselgenerators.repaired"
                        : "message.mekanismdieselgenerators.oil", String.format(java.util.Locale.ROOT, "%.0f", be.maintenance().oilWithLoop() * 100)), true);
            } else {
                player.displayClientMessage(Component.translatable("message.mekanismdieselgenerators.oil_full"), true);
            }
        }
        return net.minecraft.world.ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        MachineData.Cell c = cellOf(state);
        if (c == null) return InteractionResult.PASS;
        if (type.isProcess()) {
            com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity pbe = processController(level, state, pos);
            if (pbe == null) return InteractionResult.PASS;
            if (!level.isClientSide) {
                if (player.isShiftKeyDown()) {
                    for (Component line : pbe.statusLines()) player.sendSystemMessage(line);
                } else {
                    player.openMenu(new net.minecraft.world.SimpleMenuProvider(
                            (id, inv, p) -> new com.jambonbeurre78.mdg.menu.ProcessMenu(id, inv, pbe),
                            Component.translatable("machine.mekanismdieselgenerators." + type.id())),
                            buf -> buf.writeBlockPos(pbe.getBlockPos()));
                }
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        GensetControllerBlockEntity be = controller(level, state, pos);
        if (be == null) return InteractionResult.PASS;
        if (!level.isClientSide) {
            if (player.isShiftKeyDown()) {
                for (Component line : be.statusLines()) player.sendSystemMessage(line);
            } else {
                player.openMenu(new net.minecraft.world.SimpleMenuProvider(
                        (id, inv, p) -> new com.jambonbeurre78.mdg.menu.GensetMenu(id, inv, be),
                        Component.translatable("machine.mekanismdieselgenerators." + type.id())),
                        buf -> buf.writeBlockPos(be.getBlockPos()));
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        MachineData.Cell c = cellOf(state);
        return c != null && ControllerCategory.isController(c.symbol());
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        GensetControllerBlockEntity be = controller(level, state, pos);
        return be == null ? 0 : be.comparatorLevel();
    }

    // ------------------------------------------------------------------ exhaust outlet

    @Override
    public boolean connectsExhaust(BlockGetter level, BlockPos pos, BlockState state, Direction side) {
        MachineData.Cell c = cellOf(state);
        if (c == null) return false;
        if (flueOutlet(type)) {
            // a fired unit's flue gas port (the steam boiler's duct): exhaust pipes take its flue gas to a stack
            MachineData.Port p = MachineData.get(type).portAt(c.local());
            return p != null && p.kind() == MachineData.PortKind.GASOUT && Multiblock.toWorld(state.getValue(FACING), p.face()) == side;
        }
        return side == Direction.UP && c.local().equals(MachineData.get(type).outlet);
    }

    /** Machines whose gas port is a flue gas outlet for exhaust pipes (not a gas port for fluid pipes). */
    public static boolean flueOutlet(MachineType type) {
        var u = com.jambonbeurre78.mdg.process.RefineryUnit.of(type);
        return u != null && u.special() == com.jambonbeurre78.mdg.process.RefineryUnit.Special.BOILER;
    }

    // ------------------------------------------------------------------ controller block entity

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        MachineData.Cell c = cellOf(state);
        if (c == null) return null;
        if (!c.local().equals(MachineData.get(type).controller)) {
            return MachineData.get(type).portAt(c.local()) != null ? new PortPartBlockEntity(pos, state) : null;
        }
        if (type.isProcess()) return new com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity(pos, state);
        return new GensetControllerBlockEntity(pos, state);
    }

    @Nullable
    @Override
    @SuppressWarnings("unchecked")
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> t) {
        if (t == ModBlockEntities.PROCESS_CONTROLLER.get()) {
            return level.isClientSide
                    ? (l, p, s, be) -> ((com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity) be).clientTick()
                    : (l, p, s, be) -> ((com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity) be).serverTick();
        }
        if (t != ModBlockEntities.GENSET_CONTROLLER.get()) return null;
        return level.isClientSide
                ? (l, p, s, be) -> ((GensetControllerBlockEntity) be).clientTick()
                : (l, p, s, be) -> ((GensetControllerBlockEntity) be).serverTick();
    }
}

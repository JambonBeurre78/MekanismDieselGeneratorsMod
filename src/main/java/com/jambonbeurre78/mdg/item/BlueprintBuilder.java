package com.jambonbeurre78.mdg.item;

import com.jambonbeurre78.mdg.MDG;
import com.jambonbeurre78.mdg.genset.MachineData;
import com.jambonbeurre78.mdg.genset.MachineType;
import com.jambonbeurre78.mdg.genset.Multiblock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * The blueprint builds its machine block by block, like a printer: a few cells a tick from the ground up, each placed
 * block with its sound and a spark. A build stops when the player walks away, changes dimension or leaves; at the end
 * the machine forms, or the player is told what is missing.
 */
@EventBusSubscriber(modid = MDG.MODID)
public final class BlueprintBuilder {
    private BlueprintBuilder() {}

    /** Cells handled per tick (the marine engine, 777 cells, takes about 10 s). */
    public static final int PER_TICK = 4;

    private static final class Job {
        final Player player;
        final MachineType type;
        final BlueprintItem.Anchor anchor;
        final InteractionHand hand;
        final ArrayDeque<MachineData.Cell> todo;
        final Map<Character, Integer> missing = new TreeMap<>();
        int placed, blocked;

        Job(Player player, MachineType type, BlueprintItem.Anchor anchor, InteractionHand hand, List<MachineData.Cell> cells) {
            this.player = player;
            this.type = type;
            this.anchor = anchor;
            this.hand = hand;
            this.todo = new ArrayDeque<>(cells);
        }
    }

    private static final Map<UUID, Job> JOBS = new HashMap<>();

    public static boolean busy(Player player) {
        return JOBS.containsKey(player.getUUID());
    }

    /** Starts (or restarts) building the projection of the blueprint in the given hand. */
    public static void start(Player player, MachineType type, BlueprintItem.Anchor anchor, InteractionHand hand) {
        if (player.level().isClientSide) return;
        JOBS.put(player.getUUID(), new Job(player, type, anchor, hand, BlueprintItem.cellsInOrder(type)));
        player.displayClientMessage(Component.translatable("message.mekanismdieselgenerators.blueprint.building",
                Component.translatable("machine.mekanismdieselgenerators." + type.id())), true);
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        if (JOBS.isEmpty()) return;
        Iterator<Job> it = JOBS.values().iterator();
        while (it.hasNext()) {
            Job job = it.next();
            Player p = job.player;
            if (p.isRemoved() || !p.isAlive() || !(p.level() instanceof ServerLevel level)
                    || p.distanceToSqr(job.anchor.origin().getCenter()) > BlueprintItem.REACH * BlueprintItem.REACH * 4) {
                it.remove();
                continue;
            }
            int done = 0;
            while (done < PER_TICK && !job.todo.isEmpty()) {
                MachineData.Cell c = job.todo.poll();
                switch (BlueprintItem.placeCell(level, p, job.anchor, c)) {
                    case PLACED -> {
                        job.placed++;
                        done++;
                        BlockPos pos = Multiblock.toWorld(job.anchor.origin(), job.anchor.facing(), c.local());
                        level.playSound(null, pos, SoundEvents.NETHERITE_BLOCK_PLACE, SoundSource.BLOCKS, 0.5f, 0.9f + level.random.nextFloat() * 0.2f);
                        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 4, 0.3, 0.3, 0.3, 0.02);
                    }
                    case MISSING -> job.missing.merge(c.symbol(), 1, Integer::sum);
                    case BLOCKED -> job.blocked++;
                    default -> { }
                }
            }
            if (job.todo.isEmpty()) {
                it.remove();
                ItemStack held = p.getItemInHand(job.hand);
                BlueprintItem.finish(level, p, job.type, job.anchor, held.getItem() instanceof BlueprintItem ? held : null,
                        job.placed, job.missing, job.blocked);
            }
        }
    }
}

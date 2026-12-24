package com.jambonbeurre78.mdg.exhaust;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * Call from the genset controller BlockEntity server tick:
 *
 *   exhaust.tick(serverLevel, outletWorldPos, running, loadFraction, accelerating);
 *   energyOut *= exhaust.efficiency();
 *
 * outletWorldPos = structure origin + rotate(local offset of turbo cell (2, 6, 2)) using the
 * multiblock facing (turbo module pos (0,4,2) + outlet cell (2,2,0) -> local (2,6,2)).
 */
public class GensetExhaustHandler {
    private ExhaustNetwork.Result cached;
    private int timer;
    private boolean dirty = true;
    private int lastSmoke = -1;

    /** Call from neighbour-changed events of pipes near the genset, or just rely on the timer. */
    public void markDirty() { dirty = true; }

    public double efficiency() { return cached == null ? 1.0 : cached.efficiency(); }

    public boolean polluting() { return cached != null && cached.polluting(); }

    /** Where the gases come out: the open stacks, else the leaks, else the outlet. */
    public java.util.List<BlockPos> releasePoints(BlockPos outlet) {
        if (cached == null) return java.util.List.of(outlet);
        if (!cached.polluting() && !cached.stacks().isEmpty()) return cached.stacks();
        if (!cached.leaks().isEmpty()) return cached.leaks();
        return cached.connected() ? cached.stacks() : java.util.List.of(outlet);
    }

    /** Silencers on the line (0 = none). */
    public int silencers() { return cached == null ? 0 : cached.silencers(); }

    /** First stack reached by the line (for the stack sound), or null. */
    public BlockPos firstStack() {
        return cached == null || cached.stacks().isEmpty() ? null : cached.stacks().get(0);
    }

    public void tick(ServerLevel level, BlockPos outlet, boolean running, double load, boolean accelerating) {
        if (dirty || ++timer >= 40) {
            cached = ExhaustNetwork.trace(level, outlet);
            timer = 0;
            dirty = false;
        }
        int smoke = ExhaustStackBlock.smokeFor(running, load, accelerating);
        if (smoke != lastSmoke || level.getGameTime() % 100 == 0) {
            for (BlockPos st : cached.stacks()) {
                BlockState s = level.getBlockState(st);
                if (s.hasProperty(ExhaustStackBlock.SMOKE) && s.getValue(ExhaustStackBlock.SMOKE) != smoke) {
                    level.setBlock(st, s.setValue(ExhaustStackBlock.SMOKE, smoke), 2);
                }
            }
            lastSmoke = smoke;
        }
        if (!running || !cached.polluting()) return;
        double radius = com.jambonbeurre78.mdg.Config.POLLUTION_RADIUS.get();
        // fumes: smoke at every leak (or at the outlet if nothing is connected) + effects nearby
        var sources = cached.leaks().isEmpty() ? java.util.List.of(outlet) : cached.leaks();
        if (!cached.stackOutside() && cached.connected()) sources = cached.stacks();
        double haze = com.jambonbeurre78.mdg.Config.ROOM_SMOKE.get();
        if (haze > 0 && level.getGameTime() % 4 == 0) {
            // an enclosed room fills with smoke: haze spread around the leak, thicker under load;
            // the rising clouds stop under the ceiling and pile up
            double r = radius * (0.4 + 0.4 * load);
            for (BlockPos p : sources) {
                level.sendParticles(ParticleTypes.LARGE_SMOKE, p.getX() + 0.5, p.getY() - 1.0, p.getZ() + 0.5,
                        (int) Math.round((10 + 24 * load) * haze), r * 0.8, 1.5, r * 0.8, 0.003);
                // long-lived clouds all through the room: they rise, stop under the ceiling and stay
                level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, p.getX() + 0.5, p.getY() - 1.0, p.getZ() + 0.5,
                        (int) Math.round((3 + 6 * load) * haze), r * 0.8, 1.0, r * 0.8, 0.005);
            }
        }
        if (level.getGameTime() % 20 != 0) return;
        boolean effects = com.jambonbeurre78.mdg.Config.POLLUTION.get();
        for (BlockPos p : sources) {
            int puffs = (int) Math.round((6 + 6 * load) * haze);
            if (puffs > 0) level.sendParticles(ParticleTypes.LARGE_SMOKE, p.getX() + 0.5, p.getY() + 1.0, p.getZ() + 0.5,
                    puffs, 0.3, 0.2, 0.3, 0.01);
            if (!effects) continue;
            AABB box = new AABB(p).inflate(radius + 4 * load);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box)) {
                e.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 120, 0, true, true));
                e.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 120, 0, true, true));
                if (load > 0.6) e.addEffect(new MobEffectInstance(MobEffects.POISON, 60, 0, true, true));
            }
        }
    }
}

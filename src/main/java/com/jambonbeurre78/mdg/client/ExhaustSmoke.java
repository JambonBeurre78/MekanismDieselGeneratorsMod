package com.jambonbeurre78.mdg.client;

import com.jambonbeurre78.mdg.exhaust.ExhaustOutletBlock;
import com.jambonbeurre78.mdg.exhaust.ExhaustStackBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Exhaust plume at the stack, every tick (block animateTick runs too rarely for a real plume).
 * Light grey wisps at idle; under load a thick plume that darkens and speeds up; dense black clouds
 * when the engine starts or picks up load, like a big diesel. Bigger engines make bigger plumes.
 */
public final class ExhaustSmoke {
    private ExhaustSmoke() {}

    public static void tick(Level level, BlockPos stack, int feMax, boolean turbine) {
        if (stack == null || !level.isClientSide) return;
        var player = Minecraft.getInstance().player;
        double amount = com.jambonbeurre78.mdg.Config.SMOKE_AMOUNT.get();
        int dist = com.jambonbeurre78.mdg.Config.SMOKE_DISTANCE.get();
        if (amount <= 0 || player == null || player.distanceToSqr(stack.getX(), stack.getY(), stack.getZ()) > (double) dist * dist) return;
        BlockState st = level.getBlockState(stack);
        if (!st.hasProperty(ExhaustStackBlock.SMOKE)) return;
        int smoke = st.getValue(ExhaustStackBlock.SMOKE);
        if (smoke == 0) return;
        RandomSource r = level.random;
        // plume size: 1 for 8 192 FE/t, up to 3 for the biggest engines
        double size = Math.max(1.0, Math.min(3.0, Math.sqrt(Math.max(1, feMax) / 8192.0)));
        double x = stack.getX() + 0.5, y = stack.getY() + 1.0, z = stack.getZ() + 0.5;
        // horizontal outlet: the plume leaves sideways out of its mouth, then rises
        jetX = jetZ = 0;
        if (st.getBlock() instanceof ExhaustOutletBlock) {
            Direction f = st.getValue(ExhaustOutletBlock.FACING);
            x += f.getStepX() * 0.55;
            z += f.getStepZ() * 0.55;
            y = stack.getY() + 0.5;
            double jet = 0.12 + 0.03 * smoke;
            jetX = f.getStepX() * jet;
            jetZ = f.getStepZ() * jet;
        }
        if (turbine) {   // gas turbines: hot, nearly clear exhaust, light haze only
            if (r.nextFloat() < 0.15f * smoke * amount) puff(level, r, ParticleTypes.CAMPFIRE_COSY_SMOKE, x, y, z, 0.2 * size, 0.10, 0.02, true);
            return;
        }
        if (smoke == ExhaustStackBlock.PUFFS) {   // start / acceleration: thick black billows
            int n = count(r, 14 * size * amount);
            for (int i = 0; i < n; i++) puff(level, r, ParticleTypes.LARGE_SMOKE, x, y, z, 0.5 * size, 0.20, 0.08, false);
            for (int i = 0; i < count(r, 1.5 * size * amount); i++) puff(level, r, ParticleTypes.CAMPFIRE_COSY_SMOKE, x, y, z, 0.4 * size, 0.10, 0.04, true);
            return;
        }
        double load = (smoke - 1) / 5.0;
        // body of the plume: big slow grey clouds that spread as they rise
        double body = (0.3 + 1.5 * load) * size;
        for (int i = 0; i < count(r, body * amount); i++)
            puff(level, r, ParticleTypes.CAMPFIRE_COSY_SMOKE, x, y, z, 0.3 * size, 0.05 + 0.05 * load, 0.02 + 0.03 * load, true);
        // soot: a dense black cloud that builds up with the load (a well loaded diesel)
        double soot = (load * 3.0 + load * load * 9.0) * size;
        for (int i = 0; i < count(r, soot * amount); i++)
            puff(level, r, ParticleTypes.LARGE_SMOKE, x, y, z, 0.45 * size, 0.10 + 0.10 * load, 0.05 + 0.05 * load, false);
    }

    private static double jetX, jetZ;   // sideways push of the plume (client thread only)

    private static int count(RandomSource r, double mean) {
        int n = (int) mean;
        return n + (r.nextDouble() < mean - n ? 1 : 0);
    }

    private static void puff(Level level, RandomSource r, net.minecraft.core.particles.SimpleParticleType type,
                             double x, double y, double z, double spread, double up, double drift, boolean far) {
        double px = x + (r.nextDouble() - 0.5) * spread, pz = z + (r.nextDouble() - 0.5) * spread;
        double vx = (r.nextDouble() - 0.5) * 2 * drift + jetX, vz = (r.nextDouble() - 0.5) * 2 * drift + jetZ;
        double vy = up * (0.8 + 0.4 * r.nextDouble());
        if (far) level.addAlwaysVisibleParticle(type, true, px, y, pz, vx, vy, vz);
        else level.addParticle(type, px, y, pz, vx, vy, vz);
    }
}

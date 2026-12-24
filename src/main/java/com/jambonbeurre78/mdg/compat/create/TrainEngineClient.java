package com.jambonbeurre78.mdg.compat.create;

import com.jambonbeurre78.mdg.Config;
import com.jambonbeurre78.mdg.client.LoopSound;
import com.jambonbeurre78.mdg.genset.MachineType;
import com.jambonbeurre78.mdg.registry.ModSounds;
import com.simibubi.create.content.contraptions.behaviour.MovementContext;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * Sounds and smoke of a locomotive engine on a moving contraption. The engine starts when the contraption first
 * ticks, then picks its notch from the motion like a driver on a diesel-electric: idle at a stop or when coasting /
 * braking, the top notches while accelerating, a cruising notch for the speed. One notch at a time, held a moment.
 * The sounds follow the carriage; they fade out when the contraption stops ticking (disassembled, unloaded).
 */
public final class TrainEngineClient {
    private TrainEngineClient() {}

    /** Create's default train top speed (blocks per tick, 28 m/s). */
    private static final double TOP_SPEED = 1.4;
    private static final int HOLD_TICKS = 20;

    /** Sound that follows the carriage and fades out once its engine stops ticking. */
    private static final class FollowSound extends LoopSound {
        private final State owner;

        FollowSound(SoundEvent ev, State owner, float volume, boolean loop, boolean fadeIn) {
            super(ev, owner.pos, volume, loop, fadeIn);
            this.owner = owner;
        }

        @Override
        public void tick() {
            x = owner.pos.x;
            y = owner.pos.y;
            z = owner.pos.z;
            if (owner.lastTick + 3 < owner.clock()) fadeOut();
            super.tick();
        }
    }

    private static final class State {
        TrainEngineBlock.Engine engine;
        Vec3 pos = Vec3.ZERO, lastPos;
        double speed, accel;
        int notch, target, hold, startLeft, loopDelay;
        boolean puffs;
        long lastTick;
        @Nullable FollowSound loop, oneShot;
        String loopName = "";

        long clock() { return Minecraft.getInstance().level == null ? 0 : Minecraft.getInstance().level.getGameTime(); }
    }

    /** Engine state per contraption (for its exhaust stacks), and when an exhaust stack of it last ticked. */
    private static final java.util.Map<Object, State> ENGINES = new java.util.WeakHashMap<>();
    private static final java.util.Map<Object, Long> EXHAUSTS = new java.util.WeakHashMap<>();

    /** A train exhaust: the smoke of the contraption's engine comes out of it instead of above the engine. */
    static void exhaustTick(MovementContext ctx) {
        State s = ENGINES.get(ctx.contraption);
        if (s == null || s.lastTick + 3 < s.clock()) return;
        EXHAUSTS.put(ctx.contraption, s.clock());
        smokeAt(ctx.world, ctx.position.add(0, 0.5, 0), s, s.engine.type, s.puffs);
    }

    static void tick(MovementContext ctx) {
        TrainEngineBlock.Engine engine = ctx.state.getValue(TrainEngineBlock.ENGINE);
        State s = ctx.temporaryData instanceof State st ? st : null;
        if (s == null || s.engine != engine) {
            if (s != null) stopAll(s);
            s = new State();
            s.engine = engine;
            ctx.temporaryData = s;
        }
        MachineType type = engine.type;
        ENGINES.put(ctx.contraption, s);
        if (Config.MUTE_TRAIN_SOUNDS.get() && ctx.contraption.entity instanceof com.simibubi.create.content.trains.entity.CarriageContraptionEntity cce)
            QuietCarriageSounds.quiet(cce);
        s.pos = ctx.position;
        s.lastTick = s.clock();
        // motion: speed (blocks per tick) and its smoothed change
        double v = s.lastPos == null ? 0 : ctx.position.distanceTo(s.lastPos);
        s.lastPos = ctx.position;
        if (v > 3) v = s.speed;                                   // a jump (teleport, first tick after a load)
        double a = v - s.speed;
        s.speed += (v - s.speed) * 0.2;
        s.accel += (a - s.accel) * 0.1;

        if (s.oneShot == null && s.loop == null && s.startLeft == 0) {   // first tick: the engine starts
            s.oneShot = play(s, "start", false, false);
            s.startLeft = Math.max(1, type.startTicks);
        }
        if (s.startLeft > 1) {
            s.startLeft--;
            smoke(ctx, s, type, true);
            return;
        }
        s.startLeft = 1;

        int top = type.notches().size() - 1;
        double frac = Math.min(1, s.speed / TOP_SPEED);
        int want;
        if (s.accel > 0.0008) want = top;                                      // pulling away / accelerating
        else if (s.speed > 0.02 && s.accel > -0.0008) want = Math.max(1, (int) Math.round(frac * top));   // cruising
        else want = 0;                                                         // stopped, coasting, braking
        s.target = want;
        if (s.hold > 0) s.hold--;
        if (s.hold == 0 && s.notch != s.target) {
            int n = s.notch + Integer.signum(s.target - s.notch);
            if (s.notch == 0 && n > 0) {
                cutOneShot(s);
                s.oneShot = play(s, "rampup", false, false);
                s.loopDelay = Math.max(0, type.rampUpTicks - 10);
                fadeLoop(s);
            } else if (s.notch > 0 && n == 0) {
                cutOneShot(s);
                s.oneShot = play(s, "rampdown", false, false);
                s.loopDelay = Math.max(0, type.rampDownTicks - 10);
                fadeLoop(s);
            }
            s.notch = n;
            s.hold = HOLD_TICKS;
        }
        if (s.loopDelay > 0) s.loopDelay--;
        else ensureLoop(s, type.notches().get(type.soundNotch(s.notch)) + "_loop");
        smoke(ctx, s, type, s.accel > 0.0008 && s.notch < s.target);
    }

    private static float volume() { return 1.0f; }   // the mod volume is applied live by LoopSound

    @Nullable
    private static FollowSound play(State s, String name, boolean loop, boolean fadeIn) {
        MachineType type = s.engine.type;
        SoundEvent ev = ModSounds.get(type.soundSet + "." + name);
        if (ev == null) return null;
        FollowSound snd = new FollowSound(ev, s, volume(), loop, fadeIn);
        snd.setPitch(type.soundPitch);
        Minecraft.getInstance().getSoundManager().play(snd);
        return snd;
    }

    private static void ensureLoop(State s, String name) {
        if (name.equals(s.loopName) && s.loop != null && LoopSound.playing(s.loop)) return;
        fadeLoop(s);
        s.loop = play(s, name, true, true);
        s.loopName = name;
    }

    private static void fadeLoop(State s) {
        if (s.loop != null) s.loop.fadeOut();
        s.loop = null;
        s.loopName = "";
    }

    private static void cutOneShot(State s) {
        if (s.oneShot != null) s.oneShot.fadeOut();
        s.oneShot = null;
    }

    private static void stopAll(State s) {
        fadeLoop(s);
        cutOneShot(s);
    }

    /** Exhaust above the engine (unless the contraption has a train exhaust); thick black puffs while notching up. */
    private static void smoke(MovementContext ctx, State s, MachineType type, boolean puffs) {
        s.puffs = puffs;
        Long ex = EXHAUSTS.get(ctx.contraption);
        if (ex != null && ex + 3 >= s.clock()) return;          // its exhaust stack smokes instead
        smokeAt(ctx.world, s.pos, s, type, puffs);
    }

    private static void smokeAt(net.minecraft.world.level.Level level, Vec3 at, State s, MachineType type, boolean puffs) {
        double amount = Config.SMOKE_AMOUNT.get();
        if (amount <= 0) return;
        RandomSource r = level.random;
        double load = s.notch / (double) Math.max(1, type.notches().size() - 1);
        double mean = ((puffs ? 2.5 : 0.25) + 1.5 * load) * amount;
        int n = (int) mean + (r.nextDouble() < mean - (int) mean ? 1 : 0);
        for (int i = 0; i < n; i++) {
            double px = at.x + (r.nextDouble() - 0.5) * 0.4, pz = at.z + (r.nextDouble() - 0.5) * 0.4;
            level.addParticle(puffs || load > 0.5 ? ParticleTypes.LARGE_SMOKE : ParticleTypes.SMOKE,
                    px, at.y + 0.6, pz, (r.nextDouble() - 0.5) * 0.04, 0.08 + 0.1 * load, (r.nextDouble() - 0.5) * 0.04);
        }
    }
}

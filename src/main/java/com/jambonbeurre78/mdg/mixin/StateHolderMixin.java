package com.jambonbeurre78.mdg.mixin;

import com.google.common.collect.Table;
import com.jambonbeurre78.mdg.state.CompactNeighbours;
import it.unimi.dsi.fastutil.objects.Reference2ObjectArrayMap;
import net.minecraft.world.level.block.state.StateHolder;
import net.minecraft.world.level.block.state.properties.Property;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

/**
 * The mod's block states get a compact neighbour lookup instead of vanilla's per-state table (cells^2 memory with the
 * machines' {@code cell} property): see {@link CompactNeighbours}. Nothing else of StateHolder changes; setValue still
 * reads {@code neighbours.get(property, value)}, so FerriteCore (which then handles every state itself) does not clash.
 */
@Mixin(StateHolder.class)
public abstract class StateHolderMixin<O, S> {
    @Shadow @Final protected O owner;
    @Shadow @Final private Reference2ObjectArrayMap<Property<?>, Comparable<?>> values;
    @Shadow private Table<Property<?>, Comparable<?>, S> neighbours;

    @Inject(method = "populateNeighbours", at = @At("HEAD"), cancellable = true)
    private void mdg$compactNeighbours(Map<Map<Property<?>, Comparable<?>>, S> all, CallbackInfo ci) {
        if (this.neighbours == null && CompactNeighbours.applies(this.owner)) {
            this.neighbours = CompactNeighbours.create(this.values, all);
            ci.cancel();
        }
    }
}

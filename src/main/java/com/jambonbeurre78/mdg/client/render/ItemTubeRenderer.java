package com.jambonbeurre78.mdg.client.render;

import com.jambonbeurre78.mdg.itemtube.ItemTubeBlock;
import com.jambonbeurre78.mdg.itemtube.ItemTubeBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;

/**
 * Items travelling in a tube with a glass window: the first three stacks the server sent, drawn at half a block along their way
 * (the entry side, the centre, the exit side), moved on at the line's speed between two updates. Nothing is drawn for a
 * tube without glass.
 */
public class ItemTubeRenderer implements BlockEntityRenderer<ItemTubeBlockEntity> {
    public ItemTubeRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(ItemTubeBlockEntity be, float partial, PoseStack ps, MultiBufferSource buffers, int light, int overlay) {
        if (!ItemTubeBlock.glassRun(be.getBlockState(), be.conn()) || be.seen.isEmpty() || be.getLevel() == null) return;
        float now = be.getLevel().getGameTime() + partial;
        int i = 0;
        for (ItemTubeBlockEntity.Seen s : be.seen) {
            float p = Math.min(1f, Math.max(0f, s.progress() + (now - s.at()) * be.seenRate));
            Vec3 a = face(s.in()), b = face(s.out());
            Vec3 at = p < 0.5 ? a.lerp(CENTRE, p * 2) : CENTRE.lerp(b, (p - 0.5) * 2);
            ps.pushPose();
            // half a block (readable through the glass), the stacks spread over the height so they do not sit inside each other
            ps.translate(at.x, at.y + ((i++ % 3) - 1) * 0.1, at.z);
            ps.scale(0.5f, 0.5f, 0.5f);
            Minecraft.getInstance().getItemRenderer().renderStatic(s.stack(), ItemDisplayContext.FIXED, light, overlay, ps, buffers,
                    be.getLevel(), (int) be.getBlockPos().asLong());
            ps.popPose();
        }
    }

    private static final Vec3 CENTRE = new Vec3(0.5, 0.5, 0.5);

    private static Vec3 face(Direction d) {
        return new Vec3(0.5 + d.getStepX() * 0.5, 0.5 + d.getStepY() * 0.5, 0.5 + d.getStepZ() * 0.5);
    }
}

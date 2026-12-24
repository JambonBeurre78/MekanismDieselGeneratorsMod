package com.jambonbeurre78.mdg.client.render;

import com.jambonbeurre78.mdg.client.BbModel;
import com.jambonbeurre78.mdg.client.CommunityClient;
import com.jambonbeurre78.mdg.community.CommunityEngineBlock;
import com.jambonbeurre78.mdg.community.CommunityEngineBlockEntity;
import com.jambonbeurre78.mdg.community.EngineDef;
import com.jambonbeurre78.mdg.community.EngineDefs;
import com.jambonbeurre78.mdg.registry.ModDataComponents;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

/**
 * Draws a community engine from its main block: its Blockbench model turned like the cells (Multiblock.toWorld: the
 * model frame is the local cell frame, z = 0 facing the player who placed it), then its turning fans.
 */
public class CommunityEngineRenderer implements BlockEntityRenderer<CommunityEngineBlockEntity> {
    private final FanRenderer fans;

    public CommunityEngineRenderer(BlockEntityRendererProvider.Context ctx) { fans = new FanRenderer(ctx); }

    @Override
    public void render(CommunityEngineBlockEntity be, float partial, PoseStack ps, MultiBufferSource buffers, int light, int overlay) {
        EngineDef def = be.def();
        if (def == null) return;
        BbModel model = CommunityClient.model(def);
        Direction facing = be.getBlockState().getValue(CommunityEngineBlock.FACING);
        ps.pushPose();
        // turn about the centre of the main block, like BlockPos.rotate turns the cells around it
        ps.translate(0.5, 0, 0.5);
        ps.mulPose(Axis.YP.rotationDegrees(yaw(facing)));
        ps.translate(-0.5, 0, -0.5);
        model.render(ps, buffers, light, overlay);
        ps.popPose();
        fans.render(be, partial, ps, buffers, light, overlay);
    }

    static float yaw(Direction facing) {
        return switch (facing) {
            case EAST -> -90f;
            case SOUTH -> 180f;
            case WEST -> 90f;
            default -> 0f;
        };
    }

    @Override
    public AABB getRenderBoundingBox(CommunityEngineBlockEntity be) {
        EngineDef def = be.def();
        int r = def == null ? 1 : Math.max(def.sx(), Math.max(def.sy(), def.sz()));
        return new AABB(be.getBlockPos()).inflate(r);
    }

    @Override
    public int getViewDistance() { return 96; }

    /** The item: the whole engine shrunk to one block. */
    public static final class ItemRenderer extends BlockEntityWithoutLevelRenderer {
        public ItemRenderer() {
            super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
        }

        @Override
        public void renderByItem(ItemStack stack, ItemDisplayContext ctx, PoseStack ps, MultiBufferSource buffers, int light, int overlay) {
            EngineDef def = EngineDefs.get(true, stack.get(ModDataComponents.ENGINE.get()));
            if (def == null) return;
            BbModel model = CommunityClient.model(def);
            float sx = (model.max[0] - model.min[0]) / 16f, sy = (model.max[1] - model.min[1]) / 16f, sz = (model.max[2] - model.min[2]) / 16f;
            float s = 1f / Math.max(0.01f, Math.max(sx, Math.max(sy, sz)));
            ps.pushPose();
            ps.translate(0.5, 0.5, 0.5);
            ps.scale(s, s, s);
            ps.translate(-(model.min[0] + model.max[0]) / 32f, -(model.min[1] + model.max[1]) / 32f, -(model.min[2] + model.max[2]) / 32f);
            model.render(ps, buffers, light, overlay);
            ps.popPose();
        }
    }
}

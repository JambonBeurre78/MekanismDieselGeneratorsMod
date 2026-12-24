package com.jambonbeurre78.mdg.client.render;

import com.jambonbeurre78.mdg.MDG;
import com.jambonbeurre78.mdg.genset.ConstructionBlock;
import com.jambonbeurre78.mdg.genset.FormedPartBlock;
import com.jambonbeurre78.mdg.genset.MachineData;
import com.jambonbeurre78.mdg.genset.MachineType;
import com.jambonbeurre78.mdg.genset.Multiblock;
import com.jambonbeurre78.mdg.item.BlueprintItem;
import com.jambonbeurre78.mdg.registry.ModBlocks;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.model.data.ModelData;

/**
 * Hologram of a machine blueprint held in either hand: translucent construction blocks where they are still missing,
 * a red frame where something else is in the way (or a cell that must stay empty is not), a white frame around the
 * whole machine.
 */
@EventBusSubscriber(modid = MDG.MODID, value = Dist.CLIENT)
public final class BlueprintRenderer {
    private BlueprintRenderer() {}

    private static final float GHOST_ALPHA = 0.45f;

    /** What the aimed cell needs ("Goes here: Cold Water Port", "Wrong block..."), shown above the hotbar by BlueprintKeys. */
    @javax.annotation.Nullable public static volatile net.minecraft.network.chat.Component hovered;

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        ItemStack stack = mc.player.getItemInHand(InteractionHand.MAIN_HAND);
        if (!(stack.getItem() instanceof BlueprintItem)) stack = mc.player.getItemInHand(InteractionHand.OFF_HAND);
        hovered = null;
        if (!(stack.getItem() instanceof BlueprintItem)) return;
        BlueprintItem.Anchor anchor = BlueprintItem.anchor(stack);
        if (anchor == null || anchor.origin().distSqr(mc.player.blockPosition()) > 96 * 96) return;
        MachineType type = BlueprintItem.machine(stack);
        MachineData data = MachineData.get(type);
        Level level = mc.level;
        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer ghost = new AlphaConsumer(buffers.getBuffer(Sheets.translucentCullBlockSheet()), GHOST_ALPHA);
        var dispatcher = mc.getBlockRenderer();
        AABB box = null;
        // wrong cells: what they need (air for a cell that must stay empty)
        java.util.Map<BlockPos, BlockState> wrong = new java.util.HashMap<>();
        java.util.Map<BlockPos, BlockState> ghosts = new java.util.HashMap<>();
        for (MachineData.Cell c : data.cells) {
            BlockPos p = Multiblock.toWorld(anchor.origin(), anchor.facing(), c.local());
            box = box == null ? new AABB(p) : box.minmax(new AABB(p));
            BlockState now = level.getBlockState(p);
            if (now.getBlock() instanceof FormedPartBlock || now.getBlock() instanceof Multiblock.ExtraPart) continue;
            if (c.airCell()) {
                if (!now.isAir() && !now.canBeReplaced()) wrong.put(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                continue;
            }
            if (now.getBlock() instanceof ConstructionBlock cb && com.jambonbeurre78.mdg.genset.ControllerCategory.accepts(c.symbol(), cb.symbol)) continue;
            BlockState want = ModBlocks.constructionState(c.symbol());
            if (!now.canBeReplaced()) {
                wrong.put(p, want);
                continue;
            }
            ghosts.put(p, want);
            pose.pushPose();
            pose.translate(p.getX() - cam.x, p.getY() - cam.y, p.getZ() - cam.z);
            // a hair smaller, so the ghost never fights with the faces of real blocks around it
            pose.translate(0.5, 0.5, 0.5);
            pose.scale(0.998f, 0.998f, 0.998f);
            pose.translate(-0.5, -0.5, -0.5);
            dispatcher.getModelRenderer().renderModel(pose.last(), ghost, want, dispatcher.getBlockModel(want), 1f, 1f, 1f,
                    LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, Sheets.translucentCullBlockSheet());
            pose.popPose();
        }
        // a wrong block turns its cell red: a box of red stained glass around it
        BlockState redGlass = net.minecraft.world.level.block.Blocks.RED_STAINED_GLASS.defaultBlockState();
        VertexConsumer red = new AlphaConsumer(buffers.getBuffer(Sheets.translucentCullBlockSheet()), 0.85f);
        for (BlockPos p : wrong.keySet()) {
            pose.pushPose();
            pose.translate(p.getX() - cam.x + 0.5, p.getY() - cam.y + 0.5, p.getZ() - cam.z + 0.5);
            pose.scale(1.01f, 1.01f, 1.01f);
            pose.translate(-0.5, -0.5, -0.5);
            dispatcher.getModelRenderer().renderModel(pose.last(), red, redGlass, dispatcher.getBlockModel(redGlass), 1f, 1f, 1f,
                    LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, Sheets.translucentCullBlockSheet());
            pose.popPose();
        }
        buffers.endBatch(Sheets.translucentCullBlockSheet());
        // the ghost under the crosshair: what goes there (Cold Water Port...), framed in yellow
        BlockPos aimed = aimedCell(mc, level, ghosts, wrong, event.getPartialTick().getGameTimeDeltaPartialTick(false));
        if (aimed == null) hovered = null;
        else if (ghosts.containsKey(aimed)) {
            hovered = net.minecraft.network.chat.Component.translatable("message.mekanismdieselgenerators.blueprint.here",
                    ghosts.get(aimed).getBlock().getName());
        } else {
            BlockState need = wrong.get(aimed);
            hovered = (need.isAir() ? net.minecraft.network.chat.Component.translatable("message.mekanismdieselgenerators.blueprint.empty")
                    : net.minecraft.network.chat.Component.translatable("message.mekanismdieselgenerators.blueprint.wrong", need.getBlock().getName()))
                    .withStyle(net.minecraft.ChatFormatting.RED);
        }
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        if (aimed != null) {
            LevelRenderer.renderLineBox(pose, lines, new AABB(aimed).move(-cam.x, -cam.y, -cam.z).inflate(0.01), 1f, 0.85f, 0.1f, 1f);
        }
        for (BlockPos p : wrong.keySet()) {
            LevelRenderer.renderLineBox(pose, lines, new AABB(p).move(-cam.x, -cam.y, -cam.z).inflate(0.004), 1f, 0.2f, 0.2f, 1f);
        }
        if (box != null) {
            LevelRenderer.renderLineBox(pose, lines, box.move(-cam.x, -cam.y, -cam.z).inflate(0.02), 0.85f, 0.92f, 1f, 0.8f);
        }
        buffers.endBatch(RenderType.lines());
    }

    /** First ghost or wrong cell along the player's line of sight, stopping at other real blocks. */
    @javax.annotation.Nullable
    private static BlockPos aimedCell(Minecraft mc, Level level, java.util.Map<BlockPos, BlockState> ghosts,
                                      java.util.Map<BlockPos, BlockState> wrong, float partial) {
        if ((ghosts.isEmpty() && wrong.isEmpty()) || mc.player == null) return null;
        Vec3 eye = mc.player.getEyePosition(partial), look = mc.player.getViewVector(partial);
        BlockPos last = null;
        for (double t = 0; t <= 12; t += 0.05) {
            BlockPos p = BlockPos.containing(eye.add(look.scale(t)));
            if (p.equals(last)) continue;
            last = p;
            if (ghosts.containsKey(p) || wrong.containsKey(p)) return p;
            BlockState s = level.getBlockState(p);
            if (!s.isAir() && !s.canBeReplaced()) return null;
        }
        return null;
    }

    /** Passes the vertices through with their alpha scaled down. */
    private record AlphaConsumer(VertexConsumer inner, float alpha) implements VertexConsumer {
        @Override public VertexConsumer addVertex(float x, float y, float z) { inner.addVertex(x, y, z); return this; }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) { inner.setColor(r, g, b, (int) (a * alpha)); return this; }
        @Override public VertexConsumer setUv(float u, float v) { inner.setUv(u, v); return this; }
        @Override public VertexConsumer setUv1(int u, int v) { inner.setUv1(u, v); return this; }
        @Override public VertexConsumer setUv2(int u, int v) { inner.setUv2(u, v); return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { inner.setNormal(x, y, z); return this; }
    }
}

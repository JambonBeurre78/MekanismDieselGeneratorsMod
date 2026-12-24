package com.jambonbeurre78.mdg.compat.create;

import com.jambonbeurre78.mdg.MDG;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.AllPartialModels;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.createmod.catnip.render.CachedBuffers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/**
 * The half shaft and the brass flexible coupling on the coupling's front, both turning with the
 * shaft. Drawn by a block entity renderer (no Flywheel visual, so it is drawn the same way with or
 * without Flywheel's instancing).
 */
final class ShaftCouplingClient {
    private ShaftCouplingClient() {}

    /** Created during mod construction, so Flywheel bakes it with the other partial models. */
    static PartialModel disc;

    static void init(IEventBus modBus) {
        disc = PartialModel.of(MDG.id("block/shaft_coupling_disc"));
        modBus.addListener(ShaftCouplingClient::renderers);
    }

    private static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(CreateCompat.SHAFT_COUPLING_BE.get(), Renderer::new);
        event.registerBlockEntityRenderer(CreateCompat.MOTOR_DRIVE_END_BE.get(), DriveEndRenderer::new);
        event.registerBlockEntityRenderer(CreateCompat.SMALL_MOTOR_BE.get(), DriveEndRenderer::new);
        event.registerBlockEntityRenderer(CreateCompat.SMALL_GENERATOR_BE.get(), DriveEndRenderer::new);
        event.registerBlockEntityRenderer(CreateCompat.TDI_DRIVE_END_BE.get(), DriveEndRenderer::new);
        event.registerBlockEntityRenderer(CreateCompat.SHAFT_INPUT_BE.get(), ShaftInputRenderer::new);
    }

    /** A refinery machine's half shaft out of the drive side of its drive end cell. */
    private static final class ShaftInputRenderer extends KineticBlockEntityRenderer<ShaftInputBlockEntity> {
        ShaftInputRenderer(BlockEntityRendererProvider.Context context) {
            super(context);
        }

        @Override
        protected void renderSafe(ShaftInputBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffers,
                                  int light, int overlay) {
            renderRotatingBuffer(be, CachedBuffers.partialFacing(AllPartialModels.SHAFT_HALF, be.getBlockState(),
                    ((ShaftInputBlock) be.getBlockState().getBlock()).shaftSide(be.getBlockState())),
                    ms, buffers.getBuffer(RenderType.solid()), light);
        }
    }

    /** The motor's half shaft out of its front face (big, medium and small motors). */
    private static final class DriveEndRenderer<T extends com.simibubi.create.content.kinetics.base.KineticBlockEntity> extends KineticBlockEntityRenderer<T> {
        DriveEndRenderer(BlockEntityRendererProvider.Context context) {
            super(context);
        }

        @Override
        protected void renderSafe(T be, float partialTicks, PoseStack ms, MultiBufferSource buffers,
                                  int light, int overlay) {
            renderRotatingBuffer(be, CachedBuffers.partialFacing(AllPartialModels.SHAFT_HALF, be.getBlockState()), ms,
                    buffers.getBuffer(RenderType.solid()), light);
        }
    }

    private static final class Renderer extends KineticBlockEntityRenderer<ShaftCouplingBlockEntity> {
        Renderer(BlockEntityRendererProvider.Context context) {
            super(context);
        }

        @Override
        protected void renderSafe(ShaftCouplingBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffers,
                                  int light, int overlay) {
            BlockState state = be.getBlockState();
            VertexConsumer vc = buffers.getBuffer(RenderType.solid());
            renderRotatingBuffer(be, CachedBuffers.partialFacing(AllPartialModels.SHAFT_HALF, state), ms, vc, light);
            renderRotatingBuffer(be, CachedBuffers.partialFacing(disc, state), ms, vc, light);
        }
    }
}

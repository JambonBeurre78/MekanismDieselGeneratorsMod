package com.jambonbeurre78.mdg.client.render;

import com.jambonbeurre78.mdg.MDG;
import com.jambonbeurre78.mdg.machines.FuelMachineBlock;
import com.jambonbeurre78.mdg.machines.FuelMachineBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.model.data.ModelData;

/**
 * Moving parts of the oil pumpjack (models oil_pumpjack_anim_*, left out of its baked block models), moved as the real
 * linkage so every joint stays closed: the cranks turn about their shaft, the pitman arms run from the crank pins to the
 * equalizer (a four-bar linkage solved exactly, the beam rocking about its saddle), the horse head is an arc about the
 * beam pivot so the bridle leaves it at a fixed point and the carrier bar and polished rod move plumb, the bridle
 * stretching between the two. Still when the machine stands, easing in and out (FuelMachineBlockEntity.animAngle).
 */
public class PumpjackRenderer implements BlockEntityRenderer<FuelMachineBlockEntity> {
    // model pixels, machine facing north, origin = corner of the bottom middle block (pumpjack() in
    // tools/gen_mmm_fuel_machines.py, raised 16 px like the block models)
    private static final double BEAM_X = 10, BEAM_Y = 58;              // beam pivot (bottom of the beam on its saddle)
    private static final double CRANK_X = 25, CRANK_Y = 19, CRANK_R = 4; // crank shaft, pin radius (pin up at angle 0)
    private static final double EQ_X = 25, EQ_Y = 56;                  // pitman top (under the equalizer), beam level
    private static final double PITMAN = Math.hypot(4, 37);            // pin to equalizer: beam level with the pin at 3 o'clock
    private static final double HEAD_R = 21.5;                         // horse head arc about the pivot
    private static final double BRIDLE_TOP = 58, BRIDLE_BOTTOM = 36;   // cable from the head tangent to the carrier bar
    private static final double PIVOT_Z = 12;
    public static final String[] PARTS = {"beam", "crank", "pitman", "rod", "bridle"};

    public PumpjackRenderer(BlockEntityRendererProvider.Context ctx) {}

    public static ModelResourceLocation model(String part) {
        return ModelResourceLocation.standalone(MDG.id("block/mmm/oil_pumpjack_anim_" + part));
    }

    @Override
    public void render(FuelMachineBlockEntity be, float partial, PoseStack ps, MultiBufferSource buffers, int light, int overlay) {
        if (!be.spec.pumpsOil() || !(be.getBlockState().getBlock() instanceof FuelMachineBlock block)) return;
        var shifts = block.animParts();
        Direction facing = be.getBlockState().getValue(FuelMachineBlock.FACING);
        double crank = be.animAnglePrev + (be.animAngle - be.animAnglePrev) * partial;
        // crank pin, then the beam angle that puts the equalizer one pitman length from it
        double px = CRANK_X - CRANK_R * Math.sin(crank), py = CRANK_Y + CRANK_R * Math.cos(crank);
        double ex0 = EQ_X - BEAM_X, ey0 = EQ_Y - BEAM_Y, le = Math.hypot(ex0, ey0);
        double dx = px - BEAM_X, dy = py - BEAM_Y, ld = Math.hypot(dx, dy);
        double k = Math.max(-1, Math.min(1, (le * le + ld * ld - PITMAN * PITMAN) / (2 * le * ld)));
        double beam = Math.atan2(dy, dx) - Math.atan2(ey0, ex0) + Math.acos(k);   // radians, counterclockwise
        double ex = BEAM_X + ex0 * Math.cos(beam) - ey0 * Math.sin(beam), ey = BEAM_Y + ex0 * Math.sin(beam) + ey0 * Math.cos(beam);
        double pitman = Math.atan2(ey - py, ex - px) - Math.PI / 2;            // the arm is drawn straight up from its pin
        double rod = -HEAD_R * beam;                                           // cable paid out by the arc
        var vc = buffers.getBuffer(RenderType.cutout());
        var mr = Minecraft.getInstance().getBlockRenderer().getModelRenderer();
        for (String part : PARTS) {
            Integer shift = shifts.get(part);
            if (shift == null) continue;
            BakedModel model = Minecraft.getInstance().getModelManager().getModel(model(part));
            ps.pushPose();
            // the machine's orientation, as the blockstate turns the block models
            ps.translate(0.5, 0, 0.5);
            ps.mulPose(Axis.YP.rotationDegrees(180 - facing.toYRot()));
            ps.translate(-0.5, 0, -0.5);
            switch (part) {
                case "beam" -> rotateZ(ps, BEAM_X, BEAM_Y, beam);
                case "crank" -> rotateZ(ps, CRANK_X, CRANK_Y, crank);
                case "pitman" -> {
                    // pin of the drawn arm (EQ, one pitman length lower) onto the crank pin, then turned to the equalizer
                    ps.translate(px / 16.0, py / 16.0, PIVOT_Z / 16.0);
                    ps.mulPose(Axis.ZP.rotation((float) pitman));
                    ps.translate(-EQ_X / 16.0, -(EQ_Y - PITMAN) / 16.0, -PIVOT_Z / 16.0);
                }
                case "rod" -> ps.translate(0, rod / 16.0, 0);
                case "bridle" -> {
                    ps.translate(0, BRIDLE_TOP / 16.0, 0);
                    ps.scale(1f, (float) ((BRIDLE_TOP - BRIDLE_BOTTOM - rod) / (BRIDLE_TOP - BRIDLE_BOTTOM)), 1f);
                    ps.translate(0, -BRIDLE_TOP / 16.0, 0);
                }
                default -> {}
            }
            ps.translate(0, -shift / 16.0, 0);
            mr.renderModel(ps.last(), vc, be.getBlockState(), model, 1f, 1f, 1f, light, overlay, ModelData.EMPTY, RenderType.cutout());
            ps.popPose();
        }
    }

    private static void rotateZ(PoseStack ps, double px, double py, double radians) {
        ps.translate(px / 16.0, py / 16.0, PIVOT_Z / 16.0);
        ps.mulPose(Axis.ZP.rotation((float) radians));
        ps.translate(-px / 16.0, -py / 16.0, -PIVOT_Z / 16.0);
    }

    @Override
    public AABB getRenderBoundingBox(FuelMachineBlockEntity be) { return new AABB(be.getBlockPos()).inflate(3); }

    @Override
    public int getViewDistance() { return 96; }
}

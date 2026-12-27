package smp.payfx;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;

/** Giant sunglasses on every player, drawn only on this client. */
public class Shades extends RenderLayer<AvatarRenderState, PlayerModel> {
    Shades(RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
        super(parent);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static void register() {
        LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
            if (renderer instanceof AvatarRenderer) helper.register(new Shades((AvatarRenderer) renderer));
        });
    }

    @Override
    public void submit(PoseStack pose, SubmitNodeCollector nodes, int light, AvatarRenderState state, float a, float b) {
        if (state.isInvisible) return;
        pose.pushPose();
        getParentModel().head.translateAndRotate(pose);
        nodes.submitCustomGeometry(pose, RenderTypes.debugFilledBox(), (p, buf) -> {
            // In head space, negative y is up and negative z is forward.
            for (int side = -1; side <= 1; side += 2) {
                box(p, buf, side * 0.075f, -0.44f, -0.34f, side * 0.66f, -0.06f, -0.32f, 0xE0101018);
                box(p, buf, side * 0.64f, -0.46f, -0.34f, side * 0.69f, -0.40f, 0.20f, 0xFF000000);
                box(p, buf, side * 0.15f, -0.38f, -0.346f, side * 0.30f, -0.30f, -0.342f, 0x90FFFFFF);
            }
            box(p, buf, -0.69f, -0.48f, -0.35f, 0.69f, -0.41f, -0.31f, 0xFF000000);
        });
        pose.popPose();
    }

    static void box(PoseStack.Pose p, VertexConsumer v, float x1, float y1, float z1, float x2, float y2, float z2, int color) {
        float ax = Math.min(x1, x2), bx = Math.max(x1, x2);
        float[][] q = {
            {ax,y1,z1, bx,y1,z1, bx,y2,z1, ax,y2,z1}, {bx,y1,z2, ax,y1,z2, ax,y2,z2, bx,y2,z2},
            {ax,y1,z2, ax,y1,z1, ax,y2,z1, ax,y2,z2}, {bx,y1,z1, bx,y1,z2, bx,y2,z2, bx,y2,z1},
            {ax,y2,z1, bx,y2,z1, bx,y2,z2, ax,y2,z2}, {ax,y1,z2, bx,y1,z2, bx,y1,z1, ax,y1,z1}};
        for (float[] f : q)
            for (int i = 0; i < 12; i += 3) v.addVertex(p, f[i], f[i + 1], f[i + 2]).setColor(color);
    }
}

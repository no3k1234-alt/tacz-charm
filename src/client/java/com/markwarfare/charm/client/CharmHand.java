package com.markwarfare.charm.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.ItemTransform;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Charms held in hand, dropped or in item frames. TACZ would draw the attachment model at its real size
 * (about 1/50 of a block), so the slot icon is drawn as a 1-pixel-thick plate instead, placed like redstone.
 */
public final class CharmHand {
    private static final Map<ResourceLocation, List<float[]>> PLATES = new HashMap<>();

    private CharmHand() {
    }

    public static boolean active(ItemDisplayContext ctx) {
        return ctx != ItemDisplayContext.GUI;
    }

    /**
     * Replaces the charm item's own display transform with redstone's. ItemRenderer has already
     * applied the item's transform and translate(-0.5); undo both and apply redstone's.
     */
    public static void swapTransform(ItemStack charm, ItemDisplayContext ctx, PoseStack ps) {
        Minecraft mc = Minecraft.getInstance();
        boolean left = ctx == ItemDisplayContext.FIRST_PERSON_LEFT_HAND || ctx == ItemDisplayContext.THIRD_PERSON_LEFT_HAND;
        ItemTransform own = mc.getItemRenderer().getItemModelShaper().getItemModel(charm).getTransforms().getTransform(ctx);
        ItemTransform red = mc.getItemRenderer().getItemModelShaper().getItemModel(Items.REDSTONE).getTransforms().getTransform(ctx);
        ps.translate(0.5F, 0.5F, 0.5F);
        if (own != ItemTransform.NO_TRANSFORM) {
            float ry = left ? -own.rotation.y() : own.rotation.y(), rz = left ? -own.rotation.z() : own.rotation.z();
            ps.scale(1 / nz(own.scale.x()), 1 / nz(own.scale.y()), 1 / nz(own.scale.z()));
            ps.mulPose(new Quaternionf().rotationXYZ(own.rotation.x() * DEG, ry * DEG, rz * DEG).conjugate());
            ps.translate(-(left ? -1 : 1) * own.translation.x(), -own.translation.y(), -own.translation.z());
        }
        red.apply(left, ps);
        ps.translate(-0.5F, -0.5F, -0.5F);
    }

    private static final float DEG = (float) (Math.PI / 180);

    private static float nz(float v) {
        return Math.abs(v) < 1e-4 ? 1 : v;
    }

    /** The slot icon as a 1-pixel-thick plate like a vanilla item (0..1 box, faces z). */
    public static void plate(ResourceLocation tex, PoseStack ps, MultiBufferSource buffers, int light, int overlay) {
        List<float[]> quads = PLATES.computeIfAbsent(tex, CharmHand::build);
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(tex));
        Matrix4f m = ps.last().pose();
        PoseStack.Pose pose = ps.last();
        for (float[] q : quads) {
            // 4 corners of (x, y, z, u, v), then the normal
            for (int i = 0; i < 4; i++) {
                int o = i * 5;
                vc.addVertex(m, q[o], q[o + 1], q[o + 2]).setColor(-1).setUv(q[o + 3], q[o + 4])
                        .setOverlay(overlay).setLight(light).setNormal(pose, q[20], q[21], q[22]);
            }
        }
    }

    private static List<float[]> build(ResourceLocation tex) {
        List<float[]> out = new ArrayList<>();
        float z0 = 7.5F / 16, z1 = 8.5F / 16;
        // Front and back.
        out.add(new float[]{0, 0, z1, 0, 1, 1, 0, z1, 1, 1, 1, 1, z1, 1, 0, 0, 1, z1, 0, 0, 0, 0, 1});
        out.add(new float[]{0, 1, z0, 0, 0, 1, 1, z0, 1, 0, 1, 0, z0, 1, 1, 0, 0, z0, 0, 1, 0, 0, -1});
        try (InputStream in = Minecraft.getInstance().getResourceManager().getResourceOrThrow(tex).open();
             NativeImage img = NativeImage.read(in)) {
            int w = img.getWidth(), h = img.getHeight();
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    if (!opaque(img, x, y)) {
                        continue;
                    }
                    float x0 = (float) x / w, x1 = (float) (x + 1) / w;
                    float yt = 1 - (float) y / h, yb = 1 - (float) (y + 1) / h;
                    float u0 = (x + 0.25F) / w, u1 = (x + 0.75F) / w, v0 = (y + 0.25F) / h, v1 = (y + 0.75F) / h;
                    if (!opaque(img, x - 1, y)) {
                        out.add(new float[]{x0, yb, z0, u0, v1, x0, yb, z1, u1, v1, x0, yt, z1, u1, v0, x0, yt, z0, u0, v0, -1, 0, 0});
                    }
                    if (!opaque(img, x + 1, y)) {
                        out.add(new float[]{x1, yb, z1, u0, v1, x1, yb, z0, u1, v1, x1, yt, z0, u1, v0, x1, yt, z1, u0, v0, 1, 0, 0});
                    }
                    if (!opaque(img, x, y - 1)) {
                        out.add(new float[]{x0, yt, z1, u0, v1, x1, yt, z1, u1, v1, x1, yt, z0, u1, v0, x0, yt, z0, u0, v0, 0, 1, 0});
                    }
                    if (!opaque(img, x, y + 1)) {
                        out.add(new float[]{x0, yb, z0, u0, v1, x1, yb, z0, u1, v1, x1, yb, z1, u1, v0, x0, yb, z1, u0, v0, 0, -1, 0});
                    }
                }
            }
        } catch (Exception ignored) {
            // No texture data: front and back only.
        }
        return out;
    }

    private static boolean opaque(NativeImage img, int x, int y) {
        if (x < 0 || y < 0 || x >= img.getWidth() || y >= img.getHeight()) {
            return false;
        }
        return ((img.getPixelRGBA(x, y) >>> 24) & 0xff) > 16;
    }
}

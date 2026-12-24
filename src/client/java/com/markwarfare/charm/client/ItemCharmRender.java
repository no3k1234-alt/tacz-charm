package com.markwarfare.charm.client;

import com.markwarfare.charm.ItemCharm;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.tacz.guns.client.model.BedrockAnimatedModel;
import com.tacz.guns.client.model.IFunctionalRenderer;
import com.tacz.guns.client.model.bedrock.BedrockModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Draws the item carried by an item charm at the charm_item_hold bone, like a dropped item.
 * The charm's AttachmentRender calls {@link #begin} right before TACZ draws the charm model.
 */
public final class ItemCharmRender implements IFunctionalRenderer {
    private static final ItemCharmRender INSTANCE = new ItemCharmRender();
    // GROUND draws items at half size, so this makes the item about 0.68 charm-model units tall.
    private static final float SIZE = 0.085F;
    private static final Set<BedrockModel> HOOKED = Collections.newSetFromMap(new WeakHashMap<>());

    private static ItemStack current = ItemStack.EMPTY;
    private static CompoundTag lastTag;
    private static ItemStack lastStack = ItemStack.EMPTY;

    private ItemCharmRender() {
    }

    public static void begin(ItemStack charm) {
        CompoundTag tag = charm == null || charm.isEmpty() || !ItemCharm.isItemCharm(charm) ? null : ItemCharm.storedTag(charm);
        if (tag == null) {
            current = ItemStack.EMPTY;
            return;
        }
        BedrockModel model = CharmLinks.modelOf(charm);
        if (model instanceof BedrockAnimatedModel animated && model.getNode(ItemCharm.HOLD_BONE) != null && HOOKED.add(model)) {
            animated.setFunctionalRenderer(ItemCharm.HOLD_BONE, part -> INSTANCE);
        }
        if (!tag.equals(lastTag)) {
            Minecraft mc = Minecraft.getInstance();
            lastTag = tag.copy();
            lastStack = mc.level == null ? ItemStack.EMPTY
                    : ItemStack.parse(mc.level.registryAccess(), tag).orElse(ItemStack.EMPTY);
        }
        current = lastStack;
    }

    @Override
    public void render(PoseStack poseStack, VertexConsumer vertexBuffer, ItemDisplayContext transformType, int light, int overlay) {
        draw(poseStack, light, overlay, null);
    }

    @Override
    public void render(PoseStack poseStack, VertexConsumer vertexBuffer, ItemDisplayContext transformType, int light, int overlay,
                       MultiBufferSource bufferSource) {
        draw(poseStack, light, overlay, bufferSource);
    }

    private static void draw(PoseStack poseStack, int light, int overlay, MultiBufferSource buffers) {
        if (current.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        MultiBufferSource b = buffers != null ? buffers : mc.renderBuffers().bufferSource();
        poseStack.pushPose();
        // TACZ model space is flipped on y (like ModelPart).
        poseStack.mulPose(Axis.ZP.rotationDegrees(180));
        // Keep the top of the item just under the chain.
        poseStack.translate(0, -SIZE / 8F, 0);
        // Item sprites face z, the charm's visible side is x.
        poseStack.mulPose(Axis.YP.rotationDegrees(90));
        poseStack.scale(SIZE, SIZE, SIZE);
        mc.getItemRenderer().renderStatic(current, ItemDisplayContext.GROUND, light, overlay, poseStack, b, mc.level, 0);
        poseStack.popPose();
    }
}

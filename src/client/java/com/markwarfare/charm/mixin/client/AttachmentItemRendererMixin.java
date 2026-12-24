package com.markwarfare.charm.mixin.client;

import com.markwarfare.charm.TaczCharm;
import com.markwarfare.charm.client.CharmHand;
import com.mojang.blaze3d.vertex.PoseStack;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.IAttachment;
import com.tacz.guns.client.renderer.item.AttachmentItemRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws charms outside inventory slots as an icon plate, see {@link CharmHand}. */
@Mixin(AttachmentItemRenderer.class)
public abstract class AttachmentItemRendererMixin {
    @Inject(method = "renderByItem", at = @At("HEAD"), cancellable = true)
    private void taczcharm$head(ItemStack stack, ItemDisplayContext ctx, PoseStack ps, MultiBufferSource buffers, int light, int overlay, CallbackInfo ci) {
        if (!CharmHand.active(ctx) || !(stack.getItem() instanceof IAttachment a) || !TaczCharm.isCharm(a.getType(stack))) {
            return;
        }
        ps.pushPose();
        CharmHand.swapTransform(stack, ctx, ps);
        TimelessAPI.getClientAttachmentIndex(a.getAttachmentId(stack))
                .ifPresent(index -> CharmHand.plate(index.getSlotTexture(), ps, buffers, light, overlay));
        ps.popPose();
        ci.cancel();
    }
}

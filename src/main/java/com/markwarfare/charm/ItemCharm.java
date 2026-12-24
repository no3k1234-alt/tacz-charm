package com.markwarfare.charm;

import com.tacz.guns.api.item.IAttachment;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.minecraft.world.level.Level;

/**
 * Item charm: the empty item charm (chain only, ids item / item_short / item_long) plus any item in a
 * crafting grid gives an item charm that carries that item. The item is used up. The carried item is
 * stored in the attachment stack's custom data, which TACZ keeps when the charm is put on a gun
 * (it saves the whole attachment stack), and the client draws it at the charm_item_hold bone.
 */
public final class ItemCharm {
    public static final String KEY = "TaczCharmItem";
    public static final String HOLD_BONE = "charm_item_hold";

    private ItemCharm() {
    }

    public static boolean isEmptyCharm(ItemStack stack) {
        return isItemCharm(stack) && storedTag(stack) == null;
    }

    public static boolean isItemCharm(ItemStack stack) {
        IAttachment a = IAttachment.getIAttachmentOrNull(stack);
        if (a == null) {
            return false;
        }
        ResourceLocation id = a.getAttachmentId(stack);
        if (id == null || !TaczCharm.MOD_ID.equals(id.getNamespace())) {
            return false;
        }
        String p = id.getPath();
        return p.equals("item") || p.equals("item_short") || p.equals("item_long");
    }

    public static CompoundTag storedTag(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return null;
        }
        CompoundTag tag = data.copyTag();
        return tag.contains(KEY, 10) ? tag.getCompound(KEY) : null;
    }

    public static final class Recipe extends CustomRecipe {
        public Recipe(CraftingBookCategory category) {
            super(category);
        }

        // Returns {charm slot, item slot} or null.
        private static int[] find(CraftingInput input) {
            int charm = -1, item = -1;
            for (int i = 0; i < input.size(); i++) {
                ItemStack s = input.getItem(i);
                if (s.isEmpty()) {
                    continue;
                }
                if (charm < 0 && isEmptyCharm(s)) {
                    charm = i;
                } else if (item < 0 && !isItemCharm(s)) {
                    item = i;
                } else {
                    return null;
                }
            }
            return charm >= 0 && item >= 0 ? new int[]{charm, item} : null;
        }

        @Override
        public boolean matches(CraftingInput input, Level level) {
            return find(input) != null;
        }

        @Override
        public ItemStack assemble(CraftingInput input, HolderLookup.Provider provider) {
            int[] f = find(input);
            if (f == null) {
                return ItemStack.EMPTY;
            }
            ItemStack out = input.getItem(f[0]).copyWithCount(1);
            ItemStack carried = input.getItem(f[1]).copyWithCount(1);
            CustomData.update(DataComponents.CUSTOM_DATA, out, tag -> tag.put(KEY, carried.save(provider)));
            out.set(DataComponents.CUSTOM_NAME, Component.translatable("taczcharm.item_charm.named", carried.getHoverName())
                    .withStyle(s -> s.withItalic(false)));
            return out;
        }

        @Override
        public boolean canCraftInDimensions(int w, int h) {
            return w * h >= 2;
        }

        @Override
        public RecipeSerializer<?> getSerializer() {
            return SERIALIZER;
        }
    }

    public static final RecipeSerializer<Recipe> SERIALIZER = new SimpleCraftingRecipeSerializer<>(Recipe::new);

    public static void register() {
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, ResourceLocation.fromNamespaceAndPath(TaczCharm.MOD_ID, "item_charm"), SERIALIZER);
    }
}

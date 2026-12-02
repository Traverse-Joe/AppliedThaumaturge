package com.traverse.appliedthaumaturge.client.jei;

import appeng.api.stacks.GenericStack;
import appeng.client.api.integrations.jei.IngredientConverter;
import com.leclowndu93150.thaumaturge.api.aspect.AspectInstance;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.compat.jei.ingredient.AspectIngredientType;
import com.traverse.appliedthaumaturge.me.key.EssentiaKey;
import mezz.jei.api.ingredients.IIngredientType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import org.jetbrains.annotations.Nullable;

/**
 * Lets AE2 turn JEI aspects into essentia keys, so aspects can be dragged into config slots (essentia buses, storage
 * bus, level emitter) and looked up from terminals.
 */
public class EssentiaIngredientConverter implements IngredientConverter<AspectInstance> {
    @Override
    public IIngredientType<AspectInstance> getIngredientType() {
        return AspectIngredientType.INSTANCE;
    }

    @Nullable
    @Override
    public AspectInstance getIngredientFromStack(GenericStack stack) {
        if (!(stack.what() instanceof EssentiaKey key) || Minecraft.getInstance().level == null) {
            return null;
        }
        Holder<IAspect> aspect = key.holderOrNull(Minecraft.getInstance().level.registryAccess());
        return aspect == null ? null : new AspectInstance(aspect, (int) Math.max(1, Math.min(Integer.MAX_VALUE, stack.amount())));
    }

    @Nullable
    @Override
    public GenericStack getStackFromIngredient(AspectInstance ingredient) {
        EssentiaKey key = EssentiaKey.of(ingredient.aspect());
        return key == null ? null : new GenericStack(key, Math.max(1, ingredient.amount()));
    }
}

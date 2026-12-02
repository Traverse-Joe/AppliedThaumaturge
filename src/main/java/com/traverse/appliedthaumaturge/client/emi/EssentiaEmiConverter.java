package com.traverse.appliedthaumaturge.client.emi;

import appeng.api.integrations.emi.EmiStackConverter;
import appeng.api.integrations.emi.EmiStackConverters;
import appeng.api.stacks.GenericStack;
import com.leclowndu93150.thaumaturge.api.aspect.AspectInstance;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.compat.jei.ingredient.AspectIngredientType;
import com.traverse.appliedthaumaturge.me.key.EssentiaKey;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.jemi.JemiUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;

public class EssentiaEmiConverter implements EmiStackConverter {
    public static void register() {
        EmiStackConverters.register(new EssentiaEmiConverter());
    }

    @Override
    public Class<?> getKeyType() {
        return EssentiaKey.class;
    }

    @Override
    public EmiStack toEmiStack(GenericStack stack) {
        if (!(stack.what() instanceof EssentiaKey key) || Minecraft.getInstance().level == null || !ModList.get().isLoaded("jei")) {
            return EmiStack.EMPTY;
        }
        Holder<IAspect> aspect = key.holderOrNull(Minecraft.getInstance().level.registryAccess());
        if (aspect == null) {
            return EmiStack.EMPTY;
        }
        int amount = (int) Math.max(1, Math.min(Integer.MAX_VALUE, stack.amount()));
        return JemiUtil.getStack(AspectIngredientType.INSTANCE, new AspectInstance(aspect, amount));
    }

    @Nullable
    @Override
    @SuppressWarnings("unchecked")
    public GenericStack toGenericStack(EmiStack stack) {
        if (!(stack.getKey() instanceof Holder<?> holder) || !(holder.value() instanceof IAspect)) {
            return null;
        }
        EssentiaKey key = EssentiaKey.of((Holder<IAspect>) holder);
        return key == null ? null : new GenericStack(key, Math.max(1, stack.getAmount()));
    }
}

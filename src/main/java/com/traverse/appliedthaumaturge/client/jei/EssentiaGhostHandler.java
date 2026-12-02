package com.traverse.appliedthaumaturge.client.jei;

import appeng.api.stacks.GenericStack;
import appeng.client.gui.AEBaseScreen;
import appeng.integration.modules.itemlists.DropTarget;
import appeng.integration.modules.itemlists.DropTargets;
import com.leclowndu93150.thaumaturge.api.aspect.AspectInstance;
import com.leclowndu93150.thaumaturge.compat.jei.ingredient.AspectIngredientType;
import com.traverse.appliedthaumaturge.me.key.EssentiaKey;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import mezz.jei.api.gui.handlers.IGhostIngredientHandler;
import mezz.jei.api.ingredients.ITypedIngredient;
import net.minecraft.client.renderer.Rect2i;

public class EssentiaGhostHandler<T extends AEBaseScreen<?>> implements IGhostIngredientHandler<T> {
    @Override
    public <I> List<Target<I>> getTargetsTyped(T screen, ITypedIngredient<I> ingredient, boolean doStart) {
        Optional<AspectInstance> aspect = ingredient.getIngredient(AspectIngredientType.INSTANCE);
        EssentiaKey key = aspect.map(a -> EssentiaKey.of(a.aspect())).orElse(null);
        if (key == null) {
            return List.of();
        }
        GenericStack stack = new GenericStack(key, Math.max(1, aspect.get().amount()));
        List<Target<I>> targets = new ArrayList<>();
        for (DropTarget target : DropTargets.getTargets(screen)) {
            if (target.canDrop(stack)) {
                targets.add(new Target<>() {
                    @Override
                    public Rect2i getArea() {
                        return target.area();
                    }

                    @Override
                    public void accept(I ignored) {
                        target.drop(stack);
                    }
                });
            }
        }
        return targets;
    }

    @Override
    public void onComplete() {
    }
}

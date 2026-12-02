package com.traverse.appliedthaumaturge.client.jei;

import appeng.client.gui.AEBaseScreen;
import java.util.List;
import mezz.jei.api.gui.handlers.IGuiContainerHandler;
import net.minecraft.client.renderer.Rect2i;

public class AEScreenExclusionHandler<T extends AEBaseScreen<?>> implements IGuiContainerHandler<T> {
    @Override
    public List<Rect2i> getGuiExtraAreas(T screen) {
        return screen.getExclusionZones();
    }
}

package com.github.noamm9.nexclusive.mixins;

import com.github.noamm9.features.Feature;
import com.github.noamm9.nexclusive.features.impl.nexclusive.leap.LeapMenuFeatures;
import com.github.noamm9.nexclusive.features.impl.nexclusive.leap.LeapMenuWindow;
import com.github.noamm9.ui.clickgui.ClickGuiScreen;
import com.github.noamm9.ui.utils.Resolution;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(value = ClickGuiScreen.class, remap = false)
public class MixinClickGuiScreen {

    @Shadow @Final private List<Object> configWindows;

    @Inject(method = "openFeatureWindow", at = @At("TAIL"))
    private void onOpenFeatureWindow(Feature feature, Float preferredX, Float preferredY, CallbackInfo ci) {
        if (feature != LeapMenuFeatures.INSTANCE || configWindows.isEmpty()) return;
        int last = configWindows.size() - 1;
        if (configWindows.get(last) instanceof LeapMenuWindow) return;

        LeapMenuWindow window = new LeapMenuWindow(feature);
        float offset = last * 18f;
        float startX = preferredX != null ? preferredX : ((Resolution.INSTANCE.getWidth() - window.getDefaultWidth()) / 2f) + offset;
        float startY = preferredY != null ? preferredY : ((Resolution.INSTANCE.getHeight() - window.getDefaultHeight()) / 2f) + offset;
        window.place(startX, startY);
        configWindows.set(last, window);
    }
}

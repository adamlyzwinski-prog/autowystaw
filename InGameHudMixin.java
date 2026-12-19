package pl.autowystaw.mixin;

import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.autowystaw.AutoWystaw;

@Mixin(InGameHud.class)
public class InGameHudMixin {
    @Inject(method = "setTitle", at = @At("HEAD"))
    private void autowystaw$title(Text title, CallbackInfo ci) {
        if (title != null) AutoWystaw.handleSold(title.getString());
    }

    @Inject(method = "setSubtitle", at = @At("HEAD"))
    private void autowystaw$subtitle(Text subtitle, CallbackInfo ci) {
        if (subtitle != null) AutoWystaw.handleSold(subtitle.getString());
    }
}

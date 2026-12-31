package fr.hideoutguide.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.SpriteContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Pixels d'une texture de bloc, telle que le pack du serveur la dessine. */
@Mixin(SpriteContents.class)
public interface SpriteAccessor {
    @Accessor("originalImage")
    NativeImage hideoutguide$image();
}

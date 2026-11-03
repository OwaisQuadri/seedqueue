package me.contaria.seedqueue.mixin.accessor;

import net.minecraft.structure.EndCityGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(EndCityGenerator.Piece.class)
public interface EndCityPieceAccessor {
    @Accessor("template")
    String seedQueue$getTemplate();
}

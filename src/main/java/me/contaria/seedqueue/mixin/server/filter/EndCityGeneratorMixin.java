package me.contaria.seedqueue.mixin.server.filter;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import me.contaria.seedqueue.filter.AASeedFilters;
import net.minecraft.structure.EndCityGenerator;
import net.minecraft.structure.StructureManager;
import net.minecraft.structure.StructurePiece;
import net.minecraft.util.BlockRotation;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;

import java.util.List;
import java.util.Random;

/**
 * End city layout keeps "was a ship placed" in static state, so two cities built at once on different threads
 * can change each other's ships. The AA filter builds cities on the SeedQueue thread, so every build takes one lock.
 */
@Mixin(EndCityGenerator.class)
public abstract class EndCityGeneratorMixin {

    @WrapMethod(method = "addPieces")
    private static void synchronizeAddPieces(StructureManager structureManager, BlockPos pos, BlockRotation rotation, List<StructurePiece> pieces, Random random, Operation<Void> original) {
        synchronized (AASeedFilters.END_CITY_LOCK) {
            original.call(structureManager, pos, rotation, pieces, random);
        }
    }
}

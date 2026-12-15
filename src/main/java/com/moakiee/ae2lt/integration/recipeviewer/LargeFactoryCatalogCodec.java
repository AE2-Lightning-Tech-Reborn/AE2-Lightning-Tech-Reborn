package com.moakiee.ae2lt.integration.recipeviewer;

import java.util.ArrayList;
import java.util.List;
import appeng.api.stacks.AEKey;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.item.ItemStack;

/** Wire representation of the server's executable factory recipe display catalog. */
public final class LargeFactoryCatalogCodec {
    public static final int PART_BYTES = 32 * 1024;
    public static final int MAX_PARTS = 2048;
    public static final int MAX_BYTES = PART_BYTES * MAX_PARTS;

    private LargeFactoryCatalogCodec() {}

    public static void write(RegistryFriendlyByteBuf buffer, List<LargeFactoryDisplayRecipe> recipes) {
        buffer.writeVarInt(recipes.size());
        for (var recipe : recipes) {
            buffer.writeUtf(recipe.idPath());
            buffer.writeIdentifier(recipe.sourceId());
            buffer.writeIdentifier(recipe.processId());
            buffer.writeVarInt(recipe.inputs().size());
            for (var input : recipe.inputs()) {
                buffer.writeVarLong(input.amount());
                buffer.writeVarInt(input.keys().size());
                for (var key : input.keys()) AEKey.STREAM_CODEC.encode(buffer, key);
            }
            buffer.writeVarInt(recipe.outputs().size());
            for (var output : recipe.outputs()) {
                AEKey.STREAM_CODEC.encode(buffer, output.key());
                buffer.writeVarLong(output.amount());
            }
            buffer.writeVarLong(recipe.energy());
            buffer.writeVarLong(recipe.highVoltage());
            buffer.writeVarLong(recipe.extremeHighVoltage());
            ItemStack.OPTIONAL_STREAM_CODEC.encode(buffer, recipe.requiredCore());
            buffer.writeVarInt(recipe.catalysts().size());
            for (var catalyst : recipe.catalysts()) ItemStack.OPTIONAL_STREAM_CODEC.encode(buffer, catalyst);
        }
    }

    public static List<LargeFactoryDisplayRecipe> read(RegistryFriendlyByteBuf buffer) {
        int count = size(buffer, MAX_BYTES / 16);
        var recipes = new ArrayList<LargeFactoryDisplayRecipe>(Math.min(count, 1024));
        for (int at = 0; at < count; at++) {
            String path = buffer.readUtf();
            var source = buffer.readIdentifier();
            var process = buffer.readIdentifier();
            int inputCount = size(buffer, 64);
            var inputs = new ArrayList<LargeFactoryDisplayRecipe.DisplayInput>(inputCount);
            for (int i = 0; i < inputCount; i++) {
                long amount = buffer.readVarLong();
                int keysCount = size(buffer, 32768);
                var keys = new ArrayList<AEKey>(Math.min(keysCount, 64));
                for (int k = 0; k < keysCount; k++) keys.add(AEKey.STREAM_CODEC.decode(buffer));
                inputs.add(new LargeFactoryDisplayRecipe.DisplayInput(keys, amount));
            }
            int outputCount = size(buffer, 8);
            var outputs = new ArrayList<LargeFactoryDisplayRecipe.DisplayOutput>(outputCount);
            for (int i = 0; i < outputCount; i++)
                outputs.add(new LargeFactoryDisplayRecipe.DisplayOutput(AEKey.STREAM_CODEC.decode(buffer), buffer.readVarLong()));
            long energy = buffer.readVarLong();
            long high = buffer.readVarLong();
            long extreme = buffer.readVarLong();
            var core = ItemStack.OPTIONAL_STREAM_CODEC.decode(buffer);
            int catalystsCount = size(buffer, 32768);
            var catalysts = new ArrayList<ItemStack>(Math.min(catalystsCount, 16));
            for (int i = 0; i < catalystsCount; i++) catalysts.add(ItemStack.OPTIONAL_STREAM_CODEC.decode(buffer));
            recipes.add(new LargeFactoryDisplayRecipe(path, source, process, inputs, outputs,
                    energy, high, extreme, core, catalysts));
        }
        if (buffer.isReadable()) throw new IllegalArgumentException("Trailing factory catalog data");
        return List.copyOf(recipes);
    }

    private static int size(RegistryFriendlyByteBuf buffer, int maximum) {
        int count = buffer.readVarInt();
        if (count < 0 || count > maximum) throw new IllegalArgumentException("Invalid factory catalog collection size");
        return count;
    }
}

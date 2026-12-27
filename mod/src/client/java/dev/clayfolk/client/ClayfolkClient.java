package dev.clayfolk.client;

import dev.clayfolk.mini.MiniContent;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.core.Registry;

public final class ClayfolkClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        Registry.register(BuiltInClientRegistries.ITEM_MODEL_TYPE, MiniContent.id("piece"), PieceItemModel.Unbaked.CODEC);
        ModelLoadingPlugin.register(plugin -> plugin.modifyBlockModelAfterBake().register((model, context) ->
                context.state().is(MiniContent.MINI_BLOCK) ? new MiniBlockModel(model) : model));
    }
}

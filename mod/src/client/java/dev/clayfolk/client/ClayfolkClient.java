package dev.clayfolk.client;

import dev.clayfolk.folk.FolkContent;
import dev.clayfolk.folk.GolemMob;
import dev.clayfolk.mini.MiniContent;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.core.Registry;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;

public final class ClayfolkClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        Loudness.register();
        Registry.register(BuiltInClientRegistries.ITEM_MODEL_TYPE, MiniContent.id("piece"), PieceItemModel.Unbaked.CODEC);
        Registry.register(BuiltInClientRegistries.SPECIAL_MODEL_RENDERER_TYPE, MiniContent.id("person"), PersonItem.Unbaked.CODEC);
        net.fabricmc.fabric.api.resource.v1.ResourceLoader.get(net.minecraft.server.packs.PackType.CLIENT_RESOURCES).registerReloadListener(MiniContent.id("clay_skins"),
                (net.minecraft.server.packs.resources.ResourceManagerReloadListener) m -> ClaySkins.reload());
        ModelLoadingPlugin.register(plugin -> plugin.modifyBlockModelAfterBake().register((model, context) ->
                context.state().is(MiniContent.MINI_BLOCK) ? new MiniBlockModel(model) : model));
        ModelLayerRegistry.registerModelLayer(SoldierRenderer.LAYER, SoldierRenderer::layer);
        draw("soldier", FolkContent.SOLDIER, SoldierRenderer::new);
        draw("dweller", dev.clayfolk.towns.TownContent.DWELLER, DwellerRenderer::new);
        draw("legionary", dev.clayfolk.legion.LegionContent.LEGIONARY, LegionRenderers.OfLegion::new);
        draw("captive", dev.clayfolk.legion.LegionContent.CAPTIVE, LegionRenderers.OfCaptive::new);
        draw("hand", dev.clayfolk.great.GreatContent.HAND, LegionRenderers.OfHand::new);
        ModelLayerRegistry.registerModelLayer(UnshapedRenderer.LAYER, UnshapedRenderer::layer);
        draw("unshaped", dev.clayfolk.legion.LegionContent.UNSHAPED, UnshapedRenderer::new);
        draw("mended", dev.clayfolk.legion.LegionContent.MENDED, LegionRenderers.OfMended::new);
        draw("courtier", dev.clayfolk.court.CourtContent.COURTIER, LegionRenderers.OfCourt::new);
        draw("brute", FolkContent.BRUTE, x -> new GolemRenderer(x, GolemMob.Kind.BRUTE));
        draw("golem", FolkContent.GOLEM, x -> new GolemRenderer(x, GolemMob.Kind.GOLEM));
        ModelLayerRegistry.registerModelLayer(ColossusRenderer.LAYER, ColossusRenderer::layer);
        draw("colossus", FolkContent.COLOSSUS, ColossusRenderer::new);
        draw("clay_boulder", FolkContent.CLAY_BOULDER, c -> new ThrownItemRenderer<>(c, 3, false));
        ModelLayerRegistry.registerModelLayer(AvatarRenderer.WIDE, () -> AvatarRenderer.layer(false));
        ModelLayerRegistry.registerModelLayer(AvatarRenderer.SLIM, () -> AvatarRenderer.layer(true));
        draw("avatar", FolkContent.AVATAR, AvatarRenderer::new);
        draw("thrown_soldier", FolkContent.THROWN_RIDER, c -> new ThrownItemRenderer<>(c, 1, false));
        draw("tiny_arrow", FolkContent.TINY_ARROW, c -> new ThrownItemRenderer<>(c, 0.35f, false));
        BlockEntityRendererProvider<dev.clayfolk.folk.TradeMatEntity, TradeMatRenderer.State> mat = TradeMatRenderer::new;
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, MiniContent.id("trade_mat"), mat);
        BlockEntityRendererProvider<dev.clayfolk.folk.AltarEntity, AltarRenderer.State> altar = AltarRenderer::new;
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, MiniContent.id("altar"), altar);
        ClientFolk.register();
        dev.clayfolk.client.under.UnderClient.register();
        PieceOutline.register();
        dev.clayfolk.folk.NoteItem.reader = n -> net.minecraft.client.Minecraft.getInstance().gui.setScreen(new NoteScreen(n));
        dev.clayfolk.folk.LetterItem.reader = l -> net.minecraft.client.Minecraft.getInstance().gui.setScreen(new LetterScreen(l));
    }

    /** Renderers share their entity's name. */
    private static <T extends Entity> void draw(String name, EntityType<T> type, EntityRendererProvider<T> renderer) {
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER, MiniContent.id(name), renderer);
    }
}

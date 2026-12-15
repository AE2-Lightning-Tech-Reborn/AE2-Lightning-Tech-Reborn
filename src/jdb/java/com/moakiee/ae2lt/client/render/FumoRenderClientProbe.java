package com.moakiee.ae2lt.client.render;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import com.moakiee.ae2lt.block.FumoBlock;
import com.moakiee.ae2lt.blockentity.FumoBlockEntity;
import com.moakiee.ae2lt.client.equipment.LightningKeyRenderHandler;
import com.moakiee.ae2lt.mixin.client.ItemStackRenderStateAccessor;
import com.moakiee.ae2lt.registry.ModFumos;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Native model-bake, mixin and submission checks, excluded from release jars.
 * Run with {@code ./gradlew runFumoRenderClient -Pae2ltFumoRenderClientProbe}.
 */
@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class FumoRenderClientProbe {
    private static boolean done;

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("ae2lt.fumoRenderClientProbe") || done) return;
        var mc = Minecraft.getInstance();
        if (!(mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)
                || mc.getOverlay() != null) return;
        done = true;
        String result;
        try {
            bindPreviewComponents();
            verifyLightningTooltip(mc);
            var blocks = List.<Block>of(ModFumos.MOAKIEE_FUMO.get(), ModFumos.CYSTRYSU_FUMO.get());
            for (Block block : blocks) {
                verifyPlaced(mc, block);
                verifyItems(mc, block);
            }
            verifyCompositeLayers();
            verifyAppearanceIsolation(mc);
            verifyNativeMixins();
            verifyFactoryCatalog();
            verifyMultiblockPip(mc);
            var guiAtlas = mc.getAtlasManager().getAtlasOrThrow(net.minecraft.data.AtlasIds.GUI);
            for (String name : List.of("electro_chime_crystal", "filter_component", "lightning_collapse_matrix", "mining_tool", "mining_block")) {
                var id = net.minecraft.resources.Identifier.parse("ae2lt:block/slot/" + name);
                require(guiAtlas.getSprite(id).contents().name().equals(id), "empty slot GUI sprite missing: " + id);
            }
            result = "PASS: 16 placed Fumo states, 8 item contexts and a complete head-spin revolution; "
                    + "custom appearance state isolation, composite layers, lightning tooltip/world icons and GUI sprites; "
                    + "native AE2/JEI Mixin application, multiblock GPU preview and complete factory catalog generations with long quantities.";
        } catch (Throwable failure) {
            failure.printStackTrace();
            result = "FAIL: " + failure;
        }
        System.out.println("FUMO_RENDER_PROBE " + result);
        try { Files.writeString(mc.gameDirectory.toPath().resolve("fumo-render-result.txt"), result); }
        catch (Exception failure) { failure.printStackTrace(); }
        mc.stop();
    }

    private static void bindPreviewComponents() {
        // 26.1 item defaults are data-driven and still unbound at the title screen.
        // Load them just for this disposable probe, without opening a saved world.
        var packs = net.minecraft.server.packs.repository.ServerPacksSource.createVanillaTrustedRepository();
        var config = new net.minecraft.server.WorldLoader.InitConfig(
                new net.minecraft.server.WorldLoader.PackConfig(
                        packs, net.minecraft.world.level.WorldDataConfiguration.DEFAULT, false, false),
                net.minecraft.commands.Commands.CommandSelection.DEDICATED,
                net.minecraft.server.permissions.PermissionSet.ALL_PERMISSIONS);
        net.minecraft.server.WorldLoader.load(config,
                data -> new net.minecraft.server.WorldLoader.DataLoadOutput<>(null, data.datapackDimensions()),
                (resources, managers, registries, cookie) -> {
                    resources.close();
                    return true;
                }, Runnable::run, Runnable::run).join();
    }

    private static void verifyLightningTooltip(Minecraft mc) {
        var atlas = mc.getAtlasManager().getAtlasOrThrow(net.minecraft.data.AtlasIds.ITEMS);
        for (String name : List.of("high_voltage_lightning", "extreme_high_voltage_lightning")) {
            var id = net.minecraft.resources.Identifier.fromNamespaceAndPath("ae2lt", "item/" + name);
            var sprite = atlas.getSprite(id);
            require(sprite.contents().name().equals(id), "missing lightning sprite " + id);
            require(sprite.atlasLocation().equals(net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_ITEMS),
                    "lightning icon must use the item atlas texture");
        }
        var keys = List.of(com.moakiee.ae2lt.me.key.LightningKey.HIGH_VOLTAGE,
                com.moakiee.ae2lt.me.key.LightningKey.EXTREME_HIGH_VOLTAGE);
        var contents = keys.stream().map(key -> new appeng.api.stacks.GenericStack(key, 128)).toList();
        var tooltip = new appeng.client.render.StorageCellClientTooltipComponent(
                new appeng.items.storage.StorageCellTooltipComponent(List.of(), contents, false, true));
        var guiState = new net.minecraft.client.renderer.state.gui.GuiRenderState();
        var graphics = new net.minecraft.client.gui.GuiGraphicsExtractor(mc, guiState, 0, 0);
        // This is the exact AE2 entry point in the reported Invalid atlas id stack.
        tooltip.extractImage(mc.font, 20, 20, tooltip.getWidth(mc.font), tooltip.getHeight(mc.font), graphics);
        int[] images = {0};
        guiState.forEachElement(element -> images[0]++,
                net.minecraft.client.renderer.state.gui.GuiRenderState.TraverseRange.ALL);
        require(images[0] >= 2, "storage-cell tooltip did not submit both lightning icons");
        for (var key : keys) {
            var renderer = LightningKeyRenderHandler.INSTANCE;
            var state = renderer.createState();
            renderer.extract(state, key, null, LightCoordsUtil.FULL_BRIGHT);
            var submissions = new ArrayList<Submission>();
            renderer.submit(new PoseStack(), state, collector(submissions), LightCoordsUtil.FULL_BRIGHT);
            require(submissions.size() == 1, "missing lightning world icon");
        }
    }

    private static void verifyPlaced(Minecraft mc, Block block) {
        BlockPos pos = new BlockPos(37, 90, -23);
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            for (boolean spinning : new boolean[] {false, true}) {
                var blockState = block.defaultBlockState().setValue(FumoBlock.FACING, facing);
                var be = new FumoBlockEntity(pos, blockState);
                if (spinning) {
                    be.toggleSpinning();
                    for (int tick = 0; tick < 15; tick++) FumoBlockEntity.clientTick(null, pos, blockState, be);
                }
                FumoBlockRenderer renderer = (FumoBlockRenderer) mc.getBlockEntityRenderDispatcher()
                        .<FumoBlockEntity, FumoBlockRenderer.State>getRenderer(be);
                require(renderer != null, "missing Fumo renderer");
                var state = renderer.createRenderState();
                renderer.extractRenderState(be, state, 0.5F, Vec3.ZERO, null);
                require(mc.getBlockEntityRenderDispatcher()
                        .<FumoBlockEntity, FumoBlockRenderer.State>getRenderer(state) == renderer,
                        "render-state dispatch lost type");
                require(state.blockPos.equals(pos), "render-state position was not extracted");
                require(state.lightCoords == LightCoordsUtil.FULL_BRIGHT, "missing detached preview lighting");
                require(state.yRotation == (spinning ? 87.0F : 0.0F), "incorrect interpolated rotation");
                var submissions = new ArrayList<Submission>();
                renderer.submit(state, new PoseStack(), collector(submissions), new CameraRenderState());
                require(submissions.size() == 1, "missing placed geometry");
                var bodyPose = submissions.getFirst().pose();
                near(bodyPose.transformPosition(new Vector3f(0.5F, 0, 0.5F)), new Vector3f(0.5F, 0, 0.5F));
                require(!state.model.isEmpty(), "empty placed block model");
            }
        }
    }

    private static void verifyItems(Minecraft mc, Block block) {
        for (var context : List.of(ItemDisplayContext.GUI, ItemDisplayContext.HEAD,
                ItemDisplayContext.GROUND, ItemDisplayContext.FIXED)) {
            for (int angle = 0; angle < (context == ItemDisplayContext.HEAD ? 360 : 1); angle += 6) {
                var state = new ItemStackRenderState();
                mc.getItemModelResolver().updateForTopItem(state, new ItemStack(block), context, null, null, 0);
                require(!state.isEmpty(), "empty item model");
                List<Vector3f> before = extents(state);
                require(!before.isEmpty(), "missing item extents");
                if (context == ItemDisplayContext.HEAD) {
                    SpinningFumoBakedModel.applyHeadSpin(state, 0, angle);
                    List<Vector3f> after = extents(state);
                    require(before.size() == after.size(), "head spin changed geometry");
                    for (int i = 0; i < before.size(); i++) {
                        near(after.get(i), new Vector3f(before.get(i)).rotateY((float) Math.toRadians(angle)));
                    }
                }
                var submissions = new ArrayList<Submission>();
                state.submit(new PoseStack(), collector(submissions), LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0);
                require(submissions.size() == 1, "missing item geometry");
            }
        }
    }

    private static void verifyAppearanceIsolation(Minecraft mc) {
        var block = ModFumos.MOAKIEE_FUMO.get();
        var observed = new ArrayList<BlockPos>();
        var appearance = new net.minecraft.client.renderer.blockentity.BlockEntityRenderer<FumoBlockEntity,
                net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState>() {
            public net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState createRenderState() {
                return new net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState();
            }
            public void extractRenderState(FumoBlockEntity entity,
                    net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState state, float partial,
                    Vec3 camera, net.minecraft.client.renderer.feature.ModelFeatureRenderer.CrumblingOverlay overlay) {
                net.minecraft.client.renderer.blockentity.BlockEntityRenderer.super.extractRenderState(
                        entity, state, partial, camera, overlay);
            }
            public void submit(net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState state,
                    PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
                observed.add(state.blockPos);
            }
        };
        FumoBlockRenderer.registerAppearance(block, appearance);
        var first = new FumoBlockEntity(new BlockPos(2, 3, 4), block.defaultBlockState());
        var second = new FumoBlockEntity(new BlockPos(8, 9, 10), block.defaultBlockState());
        FumoBlockRenderer renderer = (FumoBlockRenderer) mc.getBlockEntityRenderDispatcher()
                .<FumoBlockEntity, FumoBlockRenderer.State>getRenderer(first);
        var firstState = renderer.createRenderState();
        var secondState = renderer.createRenderState();
        renderer.extractRenderState(first, firstState, 0, Vec3.ZERO, null);
        renderer.extractRenderState(second, secondState, 0, Vec3.ZERO, null);
        var collector = collector(new ArrayList<>());
        renderer.submit(firstState, new PoseStack(), collector, new CameraRenderState());
        renderer.submit(secondState, new PoseStack(), collector, new CameraRenderState());
        require(observed.equals(List.of(first.getBlockPos(), second.getBlockPos())), "custom appearance reused another entity's state");
    }

    private static void verifyNativeMixins() throws ClassNotFoundException {
        require(com.moakiee.thunderbolt.api.client.ScreenWidgetLayout.class.isAssignableFrom(
                appeng.client.gui.WidgetContainer.class), "Thunderbolt WidgetContainer accessor did not apply");
        for (var target : List.of("mezz.jei.common.transfer.RecipeTransferService",
                "mezz.jei.gui.recipes.RecipeGuiLogic", "mezz.jei.gui.recipes.RecipeTransferButtonController")) {
            Class.forName(target);
        }
        if (net.neoforged.fml.ModList.get().isLoaded("mekanism")) {
            Class.forName("mekanism.common.tile.laser.TileEntityBasicLaser");
        }
    }

    private static void verifyFactoryCatalog() {
        var registries = net.minecraft.core.RegistryAccess.fromRegistryOfRegistries(
                net.minecraft.core.registries.BuiltInRegistries.REGISTRY);
        var recipe = new com.moakiee.ae2lt.integration.recipeviewer.LargeFactoryDisplayRecipe("probe/catalog",
                net.minecraft.resources.Identifier.parse("test:source"), net.minecraft.resources.Identifier.parse("test:process"),
                List.of(new com.moakiee.ae2lt.integration.recipeviewer.LargeFactoryDisplayRecipe.DisplayInput(
                        List.of(appeng.api.stacks.AEItemKey.of(net.minecraft.world.item.Items.IRON_INGOT)), 5_000_000_000L)),
                List.of(new com.moakiee.ae2lt.integration.recipeviewer.LargeFactoryDisplayRecipe.DisplayOutput(
                        appeng.api.stacks.AEItemKey.of(net.minecraft.world.item.Items.DIAMOND), 6_000_000_000L)),
                7_000_000_000L, 8_000_000_000L, 9_000_000_000L, ItemStack.EMPTY, List.of());
        var buffer = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), registries);
        try {
            com.moakiee.ae2lt.integration.recipeviewer.LargeFactoryCatalogCodec.write(buffer, List.of(recipe));
            byte[] data = new byte[buffer.readableBytes()];
            buffer.readBytes(data);
            int middle = data.length / 2;
            com.moakiee.ae2lt.integration.recipeviewer.LargeFactoryCatalogClient.accept(
                    new com.moakiee.ae2lt.network.LargeFactoryCatalogPacket(1001, 1, 2,
                            java.util.Arrays.copyOfRange(data, middle, data.length)), registries);
            require(com.moakiee.ae2lt.integration.recipeviewer.LargeFactoryCatalogClient.recipes().isEmpty(),
                    "partial factory generation became visible");
            com.moakiee.ae2lt.integration.recipeviewer.LargeFactoryCatalogClient.accept(
                    new com.moakiee.ae2lt.network.LargeFactoryCatalogPacket(1001, 0, 2,
                            java.util.Arrays.copyOfRange(data, 0, middle)), registries);
            var result = com.moakiee.ae2lt.integration.recipeviewer.LargeFactoryCatalogClient.recipes().getFirst();
            require(result.inputs().getFirst().amount() == 5_000_000_000L && result.energy() == 7_000_000_000L,
                    "factory catalog truncated long values");
            buffer.clear();
            com.moakiee.ae2lt.integration.recipeviewer.LargeFactoryCatalogCodec.write(buffer, List.of());
            byte[] empty = new byte[buffer.readableBytes()];
            buffer.readBytes(empty);
            com.moakiee.ae2lt.integration.recipeviewer.LargeFactoryCatalogClient.accept(
                    new com.moakiee.ae2lt.network.LargeFactoryCatalogPacket(1002, 0, 1, empty), registries);
            require(com.moakiee.ae2lt.integration.recipeviewer.LargeFactoryCatalogClient.recipes().isEmpty(),
                    "empty factory update retained old recipes");
        } finally {
            buffer.release();
        }
    }

    private static void verifyCompositeLayers() {
        var state = new ItemStackRenderState();
        var first = state.newLayer();
        first.setExtents(() -> new Vector3f[] {new Vector3f(0.5F, 0.5F, 0.25F)});
        var second = state.newLayer();
        second.setExtents(() -> new Vector3f[] {new Vector3f(0.5F, 0.5F, 0.25F)});
        SpinningFumoBakedModel.applyHeadSpin(state, 1, 90);
        var points = extents(state);
        near(points.get(0), new Vector3f(0, 0, -0.25F));
        near(points.get(1), new Vector3f(-0.25F, 0, 0));
        require(state.isAnimated(), "spin must invalidate cached item rendering");
        require(((ItemStackRenderStateAccessor) state).ae2lt$activeLayerCount() == 2, "spin changed layer count");
    }

    @SuppressWarnings("unchecked")
    private static void verifyMultiblockPip(Minecraft mc) throws ReflectiveOperationException {
        var state = new net.minecraft.client.renderer.state.gui.GuiRenderState();
        var graphics = new net.minecraft.client.gui.GuiGraphicsExtractor(mc, state, 0, 0);
        graphics.pose().translate(10, 20);
        com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockPreviewPip.submit(graphics,
                4, 6, 120, 90, 24, 24, 42, 0, 0, 1, 0.5F, 0.5F, 0.1F,
                List.of(new com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockPreviewPip.Block(
                        net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 0, 0, 0, 0),
                        new com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockPreviewPip.Block(
                                com.moakiee.ae2lt.registry.ModBlocks.CRYSTAL_CATALYZER.get().defaultBlockState(), 1, 0, 0, 0xFF33CCFF)));
        var pictures = new ArrayList<net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState>();
        state.forEachPictureInPicture(pictures::add);
        require(pictures.size() == 1, "multiblock preview was not submitted to the native GUI renderer");
        var picture = (com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockPreviewPip.State) pictures.getFirst();
        require(picture.x0() == 14 && picture.y0() == 26 && picture.blocks().size() == 2, "multiblock preview lost GUI transform or blocks");
        var type = Class.forName("com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockPreviewPip$Renderer");
        var constructor = type.getDeclaredConstructor(net.minecraft.client.renderer.MultiBufferSource.BufferSource.class);
        constructor.setAccessible(true);
        try (var renderer = (net.minecraft.client.gui.render.pip.PictureInPictureRenderer<
                com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockPreviewPip.State>) constructor.newInstance(mc.renderBuffers().bufferSource())) {
            renderer.prepare(picture, state, 1);
            int[] blits = {0};
            state.forEachElement(element -> blits[0]++, net.minecraft.client.renderer.state.gui.GuiRenderState.TraverseRange.ALL);
            require(blits[0] > 0, "multiblock GPU preview produced no GUI texture");
        }
    }

    private record Submission(String method, Matrix4f pose) {}

    private static SubmitNodeCollector collector(List<Submission> submissions) {
        return (SubmitNodeCollector) Proxy.newProxyInstance(SubmitNodeCollector.class.getClassLoader(),
                new Class<?>[] {SubmitNodeCollector.class}, (proxy, method, args) -> {
                    if (method.getName().equals("order")) return proxy;
                    if (method.getName().startsWith("submit") && args[0] instanceof PoseStack pose) {
                        submissions.add(new Submission(method.getName(), new Matrix4f(pose.last().pose())));
                        if (method.getName().equals("submitCustomGeometry")) {
                            var type = (net.minecraft.client.renderer.rendertype.RenderType) args[1];
                            try (var bytes = new com.mojang.blaze3d.vertex.ByteBufferBuilder(262144)) {
                                var buffer = new com.mojang.blaze3d.vertex.BufferBuilder(bytes, type.mode(), type.format());
                                ((SubmitNodeCollector.CustomGeometryRenderer) args[2]).render(pose.last(), buffer);
                                try (var mesh = buffer.buildOrThrow()) {
                                    require(mesh.drawState().vertexCount() > 0, "empty submitted mesh");
                                }
                            }
                        }
                        if (method.getName().equals("submitBlockModel")) {
                            require((int) args[4] == LightCoordsUtil.FULL_BRIGHT, "block lighting lost during submit");
                            require((int) args[5] == OverlayTexture.NO_OVERLAY, "incorrect damage overlay");
                            require(!((List<?>) args[2]).isEmpty(), "no submitted block parts");
                        }
                    } else throw new AssertionError("unexpected render call: " + method);
                    return null;
                });
    }

    private static List<Vector3f> extents(ItemStackRenderState state) {
        var points = new ArrayList<Vector3f>();
        state.visitExtents(point -> points.add(new Vector3f(point)));
        return points;
    }

    private static void near(Vector3f actual, Vector3f expected) {
        require(actual.distance(expected) < 0.0001F, "position " + actual + " expected " + expected);
    }

    private static void require(boolean passed, String detail) {
        if (!passed) throw new AssertionError(detail);
    }
}

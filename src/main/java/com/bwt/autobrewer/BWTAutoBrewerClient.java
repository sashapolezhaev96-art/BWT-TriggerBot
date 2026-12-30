package com.bwt.autobrewer;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.BrewingStandScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFW;

import java.util.List;

public class BWTAutoBrewerClient implements ClientModInitializer {
    private static KeyBinding openKey;
    private static final Brewer BOT = new Brewer();
    private static final List<Recipe> RECIPES = List.of(
        new Recipe("Зелье силы", Items.BLAZE_POWDER),
        new Recipe("Зелье скорости", Items.SUGAR),
        new Recipe("Зелье лечения", Items.GLISTERING_MELON_SLICE),
        new Recipe("Огнестойкость", Items.MAGMA_CREAM),
        new Recipe("Ночное зрение", Items.GOLDEN_CARROT)
    );
    private static int selected = 0;

    @Override
    public void onInitializeClient() {
        openKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
            "key.bwt_autobrewer.open", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_SHIFT,
            "category.bwt_autobrewer"
        ));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openKey.wasPressed()) {
                if (client.player != null) client.setScreen(new BrewerScreen());
            }
            BOT.tick(client);
        });
    }

    private record Recipe(String name, Item finalIngredient) {}

    private static class Brewer {
        boolean running;
        int stage;
        boolean sawBrewing;
        long lastAction;
        String status = "Ожидает варочную стойку";

        void tick(MinecraftClient client) {
            if (!running || client.player == null || client.interactionManager == null) return;
            if (!(client.player.currentScreenHandler instanceof BrewingStandScreenHandler handler)) {
                status = "Открой варочную стойку";
                return;
            }
            if (Util.getMeasuringTimeMs() - lastAction < 350) return;

            // Brewing stand slots: 0-2 bottles, 3 ingredient, 4 blaze-powder fuel.
            if (handler.getSlot(4).getStack().isEmpty()) {
                if (moveOne(client, handler, Items.BLAZE_POWDER)) {
                    status = "Загружаю топливо";
                    return;
                }
            }
            if (handler.getSlot(0).getStack().isEmpty()
                && handler.getSlot(1).getStack().isEmpty()
                && handler.getSlot(2).getStack().isEmpty()) {
                if (moveOne(client, handler, Items.POTION)) {
                    status = "Загружаю бутылочки";
                    return;
                }
                status = "Нужны бутылочки с водой";
                return;
            }

            int brewTime = handler.getProperty(0).get();
            boolean ingredientEmpty = handler.getSlot(3).getStack().isEmpty();
            if (brewTime > 0) {
                sawBrewing = true;
                status = "Варю...";
                return;
            }
            if (sawBrewing && ingredientEmpty) {
                sawBrewing = false;
                stage++;
                if (stage > 1) {
                    stage = 0;
                    for (int slot = 0; slot < 3; slot++) {
                        if (!handler.getSlot(slot).getStack().isEmpty()) {
                            client.interactionManager.clickSlot(handler.syncId, slot, 0, SlotActionType.QUICK_MOVE, client.player);
                            lastAction = Util.getMeasuringTimeMs();
                            status = "Забираю готовые зелья";
                            return;
                        }
                    }
                }
            }
            if (ingredientEmpty) {
                Item ingredient = stage == 0 ? Items.NETHER_WART : RECIPES.get(selected).finalIngredient();
                if (moveOne(client, handler, ingredient)) {
                    status = stage == 0 ? "Добавляю адский нарост" : "Добавляю ингредиент зелья";
                    return;
                }
                status = "Не хватает ингредиента: " + ingredient.getName().getString();
            } else {
                status = "Ожидаю завершения варки";
            }
        }

        private boolean moveOne(MinecraftClient client, BrewingStandScreenHandler handler, Item item) {
            PlayerInventory inventory = client.player.getInventory();
            for (int slot = 5; slot < handler.slots.size(); slot++) {
                ItemStack stack = handler.getSlot(slot).getStack();
                if (!stack.isEmpty() && stack.isOf(item)) {
                    client.interactionManager.clickSlot(handler.syncId, slot, 0, SlotActionType.QUICK_MOVE, client.player);
                    lastAction = Util.getMeasuringTimeMs();
                    return true;
                }
            }
            return false;
        }
    }

    private static class BrewerScreen extends Screen {
        protected BrewerScreen() { super(Text.literal("BWT AutoBrewer")); }

        @Override
        protected void init() {
            int center = width / 2;
            addDrawableChild(ButtonWidget.builder(Text.literal("<"), b -> {
                selected = (selected + RECIPES.size() - 1) % RECIPES.size();
                clearAndInit();
            }).dimensions(center - 105, height / 2 - 38, 30, 20).build());
            addDrawableChild(ButtonWidget.builder(Text.literal(">"), b -> {
                selected = (selected + 1) % RECIPES.size();
                clearAndInit();
            }).dimensions(center + 75, height / 2 - 38, 30, 20).build());
            addDrawableChild(ButtonWidget.builder(Text.literal(BOT.running ? "Остановить" : "Начать варку"), b -> {
                BOT.running = !BOT.running;
                if (BOT.running) { BOT.stage = 0; BOT.sawBrewing = false; BOT.status = "Запущено"; }
                clearAndInit();
            }).dimensions(center - 75, height / 2 + 5, 150, 22).build());
            addDrawableChild(ButtonWidget.builder(Text.literal("Закрыть"), b -> close()).dimensions(center - 40, height / 2 + 36, 80, 20).build());
        }

        @Override
        public void render(net.minecraft.client.gui.DrawContext context, int mouseX, int mouseY, float delta) {
            renderBackground(context, mouseX, mouseY, delta);
            super.render(context, mouseX, mouseY, delta);
            context.drawCenteredTextWithShadow(textRenderer, "BWT AutoBrewer", width / 2, height / 2 - 75, 0xFFFFFF);
            context.drawCenteredTextWithShadow(textRenderer, RECIPES.get(selected).name(), width / 2, height / 2 - 32, 0x55FFFF);
            context.drawCenteredTextWithShadow(textRenderer, BOT.status, width / 2, height / 2 + 66, 0xAAAAAA);
            context.drawCenteredTextWithShadow(textRenderer, "Открой варочную стойку перед запуском", width / 2, height / 2 + 82, 0x777777);
        }

        @Override public boolean shouldPause() { return false; }
    }
}
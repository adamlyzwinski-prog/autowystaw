package pl.autowystaw;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.item.Items;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

public class AutoWystaw implements ClientModInitializer {

    // ===== KONFIG (.minecraft/config/autowystaw.json) =====
    static class Entry {
        int slot = 1;               // slot hotbara 1-9, w którym leży item (mod go wybiera do ręki)
        int amount = 1;             // ile sztuk wystawiać jednorazowo
        int price = 9999;           // cena
        int intervalSeconds = 60;   // po ilu sekundach zdjąć i wystawić ponownie
        int itemSlotIndex = -1;     // slot w oknie enderchesta z Twoim itemem (-1 = pierwszy niepusty, bez barriera)
        transient int nextTick;
        transient boolean listed;
    }

    static class Config {
        String listCommand = "wystaw {amount} {price}";   // {amount} = ilość, {price} = cena
        String openCommand = "ah";
        int enderChestSlot = 45;                      // stały przycisk enderchest w menu /ah (-1 = dowolny enderchest)
        String enderChestName = "";                   // opcjonalnie fragment nazwy przycisku
        String soldRegex = "(?i)przedmiot na rynku.*sprzedany";
        int clickDelayTicks = 8;
        int cancelDelayTicks = 20;
        int afterSoldDelayTicks = 1;  // po sprzedaży wystawia kolejną niemal natychmiast
        List<Entry> entries = new ArrayList<>(List.of(new Entry()));
    }

    private enum Phase { IDLE, OPEN_WAIT, ENDER_WAIT }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final KeyBinding.Category CATEGORY =
            KeyBinding.Category.create(Identifier.of("autowystaw", "main"));

    private static Config config = new Config();
    private static Pattern soldPattern;
    private static boolean enabled = false;
    private static boolean openGuiRequested = false;
    private static int tick = 0;
    private static KeyBinding toggleKey, guiKey;

    private static Phase phase = Phase.IDLE;
    private static Entry current;
    private static int phaseStart;
    private static int oldSyncId;

    // ===== API dla GUI / komend =====
    static List<Entry> entries() { return config.entries; }
    static boolean isEnabled() { return enabled; }

    static void setEnabled(boolean on) {
        enabled = on;
        phase = Phase.IDLE;
        current = null;
        if (on) for (Entry e : config.entries) { e.listed = false; e.nextTick = 0; }
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player != null)
            mc.player.sendMessage(Text.literal("[AutoWystaw] " + (on ? "WŁĄCZONY" : "WYŁĄCZONY")), true);
    }

    static void saveConfig() {
        try {
            Files.writeString(configPath(), GSON.toJson(config));
        } catch (Exception ex) { ex.printStackTrace(); }
        soldPattern = Pattern.compile(config.soldRegex);
    }

    private static Path configPath() {
        return FabricLoader.getInstance().getConfigDir().resolve("autowystaw.json");
    }

    private static void loadConfig() {
        try {
            if (Files.exists(configPath())) {
                config = GSON.fromJson(Files.readString(configPath()), Config.class);
            } else {
                Files.writeString(configPath(), GSON.toJson(config));
            }
        } catch (Exception ex) { ex.printStackTrace(); }
        if (config.listCommand == null || config.listCommand.contains("{slot}")) config.listCommand = "wystaw {amount} {price}";
        soldPattern = Pattern.compile(config.soldRegex);
    }

    // ===== START =====
    @Override
    public void onInitializeClient() {
        loadConfig();

        toggleKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.autowystaw.toggle", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_R, CATEGORY));
        guiKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.autowystaw.gui", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_SHIFT, CATEGORY));

        ClientTickEvents.END_CLIENT_TICK.register(this::onTick);
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> handleSold(message.getString()));

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            dispatcher.register(buildCommand("autowystaw"));
            dispatcher.register(buildCommand("aw"));
        });
    }

    private static LiteralArgumentBuilder<FabricClientCommandSource> buildCommand(String name) {
        return ClientCommandManager.literal(name)
                .executes(ctx -> { openGuiRequested = true; return 1; })
                .then(ClientCommandManager.literal("start").executes(ctx -> { setEnabled(true); return 1; }))
                .then(ClientCommandManager.literal("stop").executes(ctx -> { setEnabled(false); return 1; }))
                .then(ClientCommandManager.literal("clear").executes(ctx -> {
                    config.entries.clear(); saveConfig();
                    ctx.getSource().sendFeedback(Text.literal("[AutoWystaw] wyczyszczono listę"));
                    return 1;
                }))
                .then(ClientCommandManager.literal("list").executes(ctx -> {
                    if (config.entries.isEmpty())
                        ctx.getSource().sendFeedback(Text.literal("[AutoWystaw] lista pusta"));
                    int i = 1;
                    for (Entry e : config.entries)
                        ctx.getSource().sendFeedback(Text.literal("[AutoWystaw] " + (i++) + ". slot " + e.slot
                                + " | " + e.amount + " szt. | " + e.price + "$ | co " + e.intervalSeconds + "s"));
                    return 1;
                }))
                .then(ClientCommandManager.literal("add")
                        .then(ClientCommandManager.argument("ilosc", IntegerArgumentType.integer(1, 64))
                                .then(ClientCommandManager.argument("cena", IntegerArgumentType.integer(1))
                                .then(ClientCommandManager.argument("sekundy", IntegerArgumentType.integer(5))
                                        .executes(ctx -> {
                                            MinecraftClient mc = MinecraftClient.getInstance();
                                            Entry e = new Entry();
                                            e.slot = mc.player.getInventory().getSelectedSlot() + 1; // item z ręki
                                            e.amount = IntegerArgumentType.getInteger(ctx, "ilosc");
                                            e.price = IntegerArgumentType.getInteger(ctx, "cena");
                                            e.intervalSeconds = IntegerArgumentType.getInteger(ctx, "sekundy");
                                            config.entries.add(e);
                                            saveConfig();
                                            ctx.getSource().sendFeedback(Text.literal("[AutoWystaw] dodano: slot " + e.slot
                                                    + " | " + e.amount + " szt. | " + e.price + "$ | co " + e.intervalSeconds + "s"));
                                            return 1;
                                        })))));
    }

    /** Wywoływane z czatu i z mixina (napisy title/subtitle na środku ekranu). */
    public static void handleSold(String text) {
        if (!enabled || soldPattern == null || phase != Phase.IDLE || text == null) return;
        if (!soldPattern.matcher(text).find()) return;
        for (Entry e : config.entries) {
            if (e.listed) {
                e.listed = false;
                e.nextTick = tick + config.afterSoldDelayTicks;
                break;
            }
        }
    }

    private void onTick(MinecraftClient mc) {
        if (mc.player == null) return;

        while (toggleKey.wasPressed()) setEnabled(!enabled);
        while (guiKey.wasPressed()) openGuiRequested = true;

        if (openGuiRequested && mc.currentScreen == null) {
            openGuiRequested = false;
            mc.setScreen(new ConfigScreen());
        }

        if (!enabled || mc.getNetworkHandler() == null || mc.interactionManager == null) return;
        tick++;

        if (phase != Phase.IDLE) {
            handleCancel(mc);
            return;
        }

        for (Entry e : config.entries) {
            if (tick < e.nextTick) continue;

            if (e.listed) {
                current = e;
                phase = Phase.OPEN_WAIT;
                phaseStart = tick;
                mc.getNetworkHandler().sendChatCommand(config.openCommand);
            } else {
                mc.player.getInventory().setSelectedSlot(Math.max(0, Math.min(8, e.slot - 1)));
                String cmd = config.listCommand
                        .replace("{slot}", String.valueOf(e.slot))
                        .replace("{amount}", String.valueOf(e.amount))
                        .replace("{price}", String.valueOf(e.price));
                mc.getNetworkHandler().sendChatCommand(cmd);
                e.listed = true;
                e.nextTick = tick + e.intervalSeconds * 20;
            }
            break;
        }
    }

    private void handleCancel(MinecraftClient mc) {
        var player = mc.player;
        ScreenHandler h = player.currentScreenHandler;
        boolean guiOpen = h != player.playerScreenHandler;

        if (tick - phaseStart > 100) { // timeout
            if (guiOpen) {
                printEnderChests(mc);
                player.closeHandledScreen();
            }
            finishCancel(false);
            return;
        }
        if (!guiOpen) return;
        if (tick - phaseStart < config.clickDelayTicks) return;

        if (phase == Phase.OPEN_WAIT) {
            for (Slot s : h.slots) {
                if (s.inventory == player.getInventory()) continue;
                if (!s.getStack().isOf(Items.ENDER_CHEST)) continue;
                if (config.enderChestSlot >= 0 && s.id != config.enderChestSlot) continue;
                if (!config.enderChestName.isEmpty() && !s.getStack().getName().getString()
                        .toLowerCase().contains(config.enderChestName.toLowerCase())) continue;
                oldSyncId = h.syncId;
                mc.interactionManager.clickSlot(h.syncId, s.id, 0, SlotActionType.PICKUP, player);
                phase = Phase.ENDER_WAIT;
                phaseStart = tick;
                return;
            }
        } else if (phase == Phase.ENDER_WAIT) {
            if (h.syncId == oldSyncId) return;
            Slot target = null;
            for (Slot s : h.slots) {
                if (s.inventory == player.getInventory()) continue;
                if (current.itemSlotIndex >= 0) {
                    if (s.id == current.itemSlotIndex) { target = s; break; }
                } else if (!s.getStack().isEmpty() && !s.getStack().isOf(Items.BARRIER)) { target = s; break; }
            }
            if (target != null) {
                mc.interactionManager.clickSlot(h.syncId, target.id, 0, SlotActionType.PICKUP, player);
                player.closeHandledScreen();
                finishCancel(true);
            }
        }
    }

    private void printEnderChests(MinecraftClient mc) {
        ScreenHandler h = mc.player.currentScreenHandler;
        mc.player.sendMessage(Text.literal("[AutoWystaw] nie znaleziono celu. Enderchesty w oknie:"), false);
        for (Slot s : h.slots) {
            if (s.inventory == mc.player.getInventory()) continue;
            if (s.getStack().isOf(Items.ENDER_CHEST))
                mc.player.sendMessage(Text.literal(" - slot " + s.id + " | " + s.getStack().getName().getString()), false);
        }
    }

    private void finishCancel(boolean ok) {
        if (current != null) {
            current.listed = false;
            current.nextTick = tick + (ok ? config.cancelDelayTicks : 40);
        }
        current = null;
        phase = Phase.IDLE;
    }
}

package pl.autowystaw;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;

public class ConfigScreen extends net.minecraft.client.gui.screen.Screen {
    private final List<TextFieldWidget[]> rows = new ArrayList<>();

    public ConfigScreen() {
        super(Text.literal("AutoWystaw"));
    }

    private TextFieldWidget field(int x, int y, int w, String value) {
        TextFieldWidget f = new TextFieldWidget(this.textRenderer, x, y, w, 20, Text.empty());
        f.setText(value);
        addDrawableChild(f);
        return f;
    }

    @Override
    protected void init() {
        rows.clear();
        int cx = this.width / 2;
        int y = 55;
        List<AutoWystaw.Entry> list = AutoWystaw.entries();

        for (int i = 0; i < list.size(); i++) {
            AutoWystaw.Entry e = list.get(i);
            TextFieldWidget slot = field(cx - 170, y, 40, String.valueOf(e.slot));
            TextFieldWidget amount = field(cx - 125, y, 40, String.valueOf(e.amount));
            TextFieldWidget price = field(cx - 80, y, 80, String.valueOf(e.price));
            TextFieldWidget secs = field(cx + 5, y, 55, String.valueOf(e.intervalSeconds));
            rows.add(new TextFieldWidget[]{slot, amount, price, secs});
            final int idx = i;
            addDrawableChild(ButtonWidget.builder(Text.literal("X"), b -> {
                apply();
                AutoWystaw.entries().remove(idx);
                this.clearAndInit();
            }).dimensions(cx + 65, y, 20, 20).build());
            y += 24;
        }

        y += 10;
        addDrawableChild(ButtonWidget.builder(Text.literal("+ Dodaj"), b -> {
            if (AutoWystaw.entries().size() < 8) {
                apply();
                AutoWystaw.entries().add(new AutoWystaw.Entry());
                this.clearAndInit();
            }
        }).dimensions(cx - 170, y, 76, 20).build());

        addDrawableChild(ButtonWidget.builder(
                Text.literal(AutoWystaw.isEnabled() ? "Stop" : "Start"), b -> {
                    apply();
                    AutoWystaw.saveConfig();
                    AutoWystaw.setEnabled(!AutoWystaw.isEnabled());
                    this.clearAndInit();
                }).dimensions(cx - 90, y, 76, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal("Zapisz"), b -> {
            apply();
            AutoWystaw.saveConfig();
            this.close();
        }).dimensions(cx - 10, y, 76, 20).build());
    }

    private void apply() {
        List<AutoWystaw.Entry> list = AutoWystaw.entries();
        for (int i = 0; i < rows.size() && i < list.size(); i++) {
            AutoWystaw.Entry e = list.get(i);
            e.slot = clamp(parse(rows.get(i)[0].getText(), e.slot), 1, 9);
            e.amount = clamp(parse(rows.get(i)[1].getText(), e.amount), 1, 64);
            e.price = Math.max(1, parse(rows.get(i)[2].getText(), e.price));
            e.intervalSeconds = Math.max(5, parse(rows.get(i)[3].getText(), e.intervalSeconds));
        }
    }

    private static int parse(String s, int fallback) {
        try { return Integer.parseInt(s.trim()); } catch (Exception ex) { return fallback; }
    }

    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        int cx = this.width / 2;
        context.drawTextWithShadow(this.textRenderer, Text.literal("AutoWystaw - co wystawiać"), cx - 170, 20, 0xFFFFFFFF);
        context.drawTextWithShadow(this.textRenderer, Text.literal("Slot"), cx - 170, 42, 0xFFAAAAAA);
        context.drawTextWithShadow(this.textRenderer, Text.literal("Ilość"), cx - 125, 42, 0xFFAAAAAA);
        context.drawTextWithShadow(this.textRenderer, Text.literal("Cena"), cx - 80, 42, 0xFFAAAAAA);
        context.drawTextWithShadow(this.textRenderer, Text.literal("Co ile s"), cx + 5, 42, 0xFFAAAAAA);
    }
}

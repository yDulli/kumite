package gg.kumite.paper.kit;

import static gg.kumite.paper.message.MessageService.formatted;
import static gg.kumite.paper.message.MessageService.placeholder;

import gg.kumite.core.kit.Kit;
import gg.kumite.core.kit.KitRule;
import gg.kumite.core.kit.WinCondition;
import gg.kumite.core.util.Durations;
import gg.kumite.paper.menu.Items;
import gg.kumite.paper.menu.Menu;
import gg.kumite.paper.menu.MenuLayout;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;

/**
 * Admin menu to change a kit's rules with clicks: toggles, +/- for durations, cycling for choices.
 */
final class KitRulesMenu extends Menu {

    /** Six rows like every menu: the kit on top, the rules centered in the middle rows. */
    private static final MenuLayout LAYOUT = new MenuLayout(6, Material.BLACK_STAINED_GLASS_PANE, null,
            Map.of("rules", IntStream.rangeClosed(1, 4)
                    .flatMap(row -> IntStream.rangeClosed(row * 9 + 1, row * 9 + 7)).boxed().toList()), true);

    private final KitService kits;
    private final MessageService messages;
    private final String kitId;

    KitRulesMenu(KitService kits, MessageService messages, LoadedKit kit) {
        super(6, messages.render(Message.KIT_RULES_TITLE, formatted("kit", kit.kit().displayName())));
        this.kits = kits;
        this.messages = messages;
        this.kitId = kit.id();
    }

    @Override
    protected void render() {
        clear();
        LoadedKit loaded = kits.kit(kitId).orElse(null);
        if (loaded == null) {
            return;
        }
        Kit kit = loaded.kit();
        KitRule[] rules = KitRule.values();
        List<Integer> slots = LAYOUT.content("rules", rules.length, size());
        for (int i = 0; i < slots.size(); i++) {
            KitRule rule = rules[i];
            List<Component> lines = new ArrayList<>(messages.lines(Message.KIT_RULES_ENTRY,
                    placeholder("rule", rule.id()), placeholder("value", rule.format(kit))));
            lines.addAll(messages.lines(hint(rule), placeholder("kit", kitId), placeholder("rule", rule.id())));
            button(slots.get(i), Items.of(icon(rule, kit)).text(lines).build(), click -> change(click, rule));
        }
        item(4, Items.from(loaded.icon()).name(messages.format(kit.displayName())).build());
        fill(LAYOUT);
    }

    private void change(Click click, KitRule rule) {
        Kit kit = kits.kit(kitId).map(LoadedKit::kit).orElse(null);
        if (kit == null) {
            return;
        }
        String value = switch (rule.type()) {
            case BOOLEAN -> String.valueOf(!Boolean.parseBoolean(rule.format(kit)));
            case DURATION -> {
                Duration current = Durations.parse(rule.format(kit));
                Duration step = rule == KitRule.MAX_DURATION
                        ? Duration.ofMinutes(click.isShift() ? 5 : 1)
                        : Duration.ofSeconds(click.isShift() ? 5 : 1);
                Duration min = rule == KitRule.MAX_DURATION ? Duration.ofMinutes(1) : Duration.ZERO;
                Duration next = click.isRight() ? current.minus(step) : current.plus(step);
                yield Durations.format(next.compareTo(min) < 0 ? min : next);
            }
            case KNOCKBACK -> next(kits.knockbackProfiles().stream().sorted().toList(), rule.format(kit));
            case WIN_CONDITION -> next(Arrays.stream(WinCondition.values()).map(WinCondition::id).toList(),
                    rule.format(kit));
            case ROUNDS -> next(List.of("1", "3", "5"), rule.format(kit));
            case TAGS -> null;
            case NUMBER -> {
                int step = click.isShift() ? 50 : 10;
                int current = Integer.parseInt(rule.format(kit));
                yield String.valueOf(Math.clamp(click.isRight() ? current - step : current + step, 10, 1000));
            }
        };
        if (value == null) {
            messages.send(click.player(), Message.KIT_RULES_HINT_COMMAND, placeholder("kit", kitId),
                    placeholder("rule", rule.id()));
            return;
        }
        kits.updateSettings(rule.apply(kit, value));
        render();
    }

    private static String next(List<String> options, String current) {
        int index = options.indexOf(current);
        return options.get((index + 1) % options.size());
    }

    private static Message hint(KitRule rule) {
        return switch (rule.type()) {
            case BOOLEAN -> Message.KIT_RULES_HINT_TOGGLE;
            case DURATION -> Message.KIT_RULES_HINT_DURATION;
            case NUMBER -> Message.KIT_RULES_HINT_NUMBER;
            case KNOCKBACK, WIN_CONDITION, ROUNDS -> Message.KIT_RULES_HINT_CYCLE;
            case TAGS -> Message.KIT_RULES_HINT_COMMAND;
        };
    }

    private static Material icon(KitRule rule, Kit kit) {
        return switch (rule.type()) {
            case BOOLEAN -> Boolean.parseBoolean(rule.format(kit)) ? Material.LIME_DYE : Material.GRAY_DYE;
            case DURATION -> Material.CLOCK;
            case KNOCKBACK -> Material.SLIME_BALL;
            case WIN_CONDITION -> Material.TARGET;
            case ROUNDS -> Material.REPEATER;
            case TAGS -> Material.NAME_TAG;
            case NUMBER -> Material.TARGET;
        };
    }
}

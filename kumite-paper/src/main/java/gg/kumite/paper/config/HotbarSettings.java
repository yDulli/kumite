package gg.kumite.paper.config;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;

/**
 * hotbar.yml: the items players get per state.
 *
 * @param items items per state
 */
public record HotbarSettings(Map<State, List<Item>> items) {

    /** The state sections of hotbar.yml: user-owned, merged and brought up to date as a whole. */
    public static final java.util.Set<String> STATES = java.util.Set.of("lobby", "queue", "event", "party-leader",
            "party-member");

    /** Player states with their own hotbar. */
    public enum State {
        LOBBY("lobby"),
        QUEUE("queue"),
        /** Signed up for an event, waiting for the start or the next fight. */
        EVENT("event"),
        /** In the lobby as the leader of a party. */
        PARTY_LEADER("party-leader"),
        /** In the lobby as a member of a party. */
        PARTY_MEMBER("party-member");

        private final String id;

        State(String id) {
            this.id = id;
        }

        public String id() {
            return id;
        }
    }

    /**
     * One hotbar item.
     *
     * @param id       name in hotbar.yml, also the text key {@code hotbar.<state>.<id>}
     * @param slot     hotbar slot 0–8
     * @param material the item
     * @param command  command run on right-click, without "/"
     */
    public record Item(String id, int slot, Material material, String command) {
    }

    public HotbarSettings {
        Map<State, List<Item>> copy = new EnumMap<>(State.class);
        for (State state : State.values()) {
            copy.put(state, List.copyOf(items.getOrDefault(state, List.of())));
        }
        items = Map.copyOf(copy);
    }

    public List<Item> items(State state) {
        return items.get(state);
    }

    /** {@link Material#isAir()} without the server's registries (config files are also read in tests). */
    static boolean isAir(Material material) {
        return material == Material.AIR || material == Material.CAVE_AIR || material == Material.VOID_AIR;
    }

    /** Reads hotbar.yml; invalid items are skipped with a warning. */
    public static HotbarSettings parse(ConfigurationSection yaml, List<String> warnings) {
        Map<State, List<Item>> items = new EnumMap<>(State.class);
        for (State state : State.values()) {
            List<Item> list = new ArrayList<>();
            ConfigurationSection section = yaml.getConfigurationSection(state.id());
            if (section != null) {
                for (String id : section.getKeys(false)) {
                    String where = "hotbar.yml: " + state.id() + "." + id;
                    int slot = section.getInt(id + ".slot", -1);
                    if (slot < 0) {
                        continue;
                    }
                    if (slot > 8) {
                        warnings.add(where + ": slot must be 0–8, skipped");
                        continue;
                    }
                    Material material = Material.matchMaterial(section.getString(id + ".material", ""));
                    if (material == null || isAir(material) || material.isLegacy()) {
                        warnings.add(where + ": unknown material '" + section.getString(id + ".material") + "', skipped");
                        continue;
                    }
                    String command = section.getString(id + ".action", "").strip();
                    if (command.startsWith("/")) {
                        command = command.substring(1);
                    }
                    if (command.isEmpty()) {
                        warnings.add(where + ": no action, skipped");
                        continue;
                    }
                    String duplicate = list.stream().filter(item -> item.slot() == slot).map(Item::id).findFirst()
                            .orElse(null);
                    if (duplicate != null) {
                        warnings.add(where + ": slot " + slot + " is already used by '" + duplicate + "', skipped");
                        continue;
                    }
                    list.add(new Item(id.toLowerCase(Locale.ROOT), slot, material, command));
                }
            }
            items.put(state, list);
        }
        return new HotbarSettings(items);
    }
}

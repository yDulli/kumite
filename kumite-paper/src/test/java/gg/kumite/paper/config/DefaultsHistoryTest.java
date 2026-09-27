package gg.kumite.paper.config;

import static org.assertj.core.api.Assertions.assertThat;

import gg.kumite.core.config.YamlUpgrader;
import gg.kumite.paper.util.BundledResources;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DefaultsHistoryTest {

    private final BundledResources resources = new BundledResources(getClass().getClassLoader());

    /** Otherwise a changed default would not reach installations that still have the old one. */
    @Test
    void everyCurrentDefaultIsInTheHistory() throws IOException {
        DefaultsHistory history = DefaultsHistory.parse(resources.read("defaults-history.json"));
        List<String> missing = new ArrayList<>();
        for (String file : DefaultsHistory.FILES) {
            Map<String, Set<String>> known = history.of(file);
            YamlUpgrader.values(resources.read(file), DefaultsHistory.opaquePaths(file)).forEach((path, value) -> {
                if (!known.getOrDefault(path, Set.of()).contains(value)) {
                    missing.add(file + " → " + path);
                }
            });
        }
        assertThat(missing).as("Run ./gradlew :kumite-paper:updateDefaultsHistory and commit defaults-history.json")
                .isEmpty();
    }
}

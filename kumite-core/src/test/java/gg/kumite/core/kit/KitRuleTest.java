package gg.kumite.core.kit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class KitRuleTest {

    private final Kit kit = Kit.create("nodebuff", "splash_potion");

    @ParameterizedTest
    @EnumSource(KitRule.class)
    void everyRuleRoundTripsItsFormattedValue(KitRule rule) {
        String value = rule.format(kit);

        assertThat(rule.apply(kit, value)).isEqualTo(kit);
    }

    @Test
    void setsTypedValues() {
        Kit changed = KitRule.BUILD.apply(kit, "on");
        changed = KitRule.PEARL_COOLDOWN.apply(changed, "10s");
        changed = KitRule.KNOCKBACK.apply(changed, "Sumo");
        changed = KitRule.WIN_CONDITION.apply(changed, "fall");
        changed = KitRule.ARENA_TAGS.apply(changed, "classic, Sumo");
        changed = KitRule.RANKED.apply(changed, "true");

        assertThat(changed.rules().build()).isTrue();
        assertThat(changed.rules().pearlCooldown()).isEqualTo(Duration.ofSeconds(10));
        assertThat(changed.rules().knockback()).isEqualTo("sumo");
        assertThat(changed.winCondition()).isEqualTo(WinCondition.FALL);
        assertThat(changed.arenaTags()).containsExactlyInAnyOrder("classic", "sumo");
        assertThat(changed.ranked()).isTrue();
        assertThat(changed.id()).isEqualTo("nodebuff");
    }

    @Test
    void rejectsInvalidValuesWithReadableMessages() {
        assertThatThrownBy(() -> KitRule.HUNGER.apply(kit, "maybe")).hasMessage("Use true or false");
        assertThatThrownBy(() -> KitRule.MAX_DURATION.apply(kit, "0s")).hasMessageContaining("longer than 0s");
        assertThatThrownBy(() -> KitRule.PEARL_COOLDOWN.apply(kit, "soon")).hasMessageContaining("Invalid duration");
        assertThatThrownBy(() -> KitRule.WIN_CONDITION.apply(kit, "points")).hasMessage("Use death, fall or hits");
        assertThatThrownBy(() -> KitRule.HITS_TO_WIN.apply(kit, "0")).hasMessage("Use a number from 1 to 1000");
        assertThatThrownBy(() -> KitRule.HITS_TO_WIN.apply(kit, "many")).hasMessage("Use a number from 1 to 1000");
        assertThatThrownBy(() -> KitRule.ARENA_TAGS.apply(kit, ",")).hasMessageContaining("At least one tag");
    }

    @Test
    void boxingAndSoupRules() {
        Kit boxing = KitRule.WIN_CONDITION.apply(KitRule.HITS_TO_WIN.apply(kit, "50"), "hits");
        assertThat(boxing.winCondition()).isEqualTo(WinCondition.HITS);
        assertThat(boxing.rules().hitsToWin()).isEqualTo(50);
        assertThat(KitRule.HITS_TO_WIN.format(boxing)).isEqualTo("50");
        assertThat(KitRule.SOUP.apply(kit, "true").rules().soup()).isTrue();
        assertThat(KitRule.SPLEEF.apply(kit, "true").rules().spleef()).isTrue();
        // Changing one rule keeps all others.
        assertThat(KitRule.SOUP.apply(boxing, "true").rules().hitsToWin()).isEqualTo(50);
        assertThat(kit.rules().hitsToWin()).isEqualTo(KitRules.DEFAULT_HITS_TO_WIN);
    }

    @Test
    void findsRulesByIdAndSuggestsValues() {
        assertThat(KitRule.byId("Natural-Regen")).contains(KitRule.NATURAL_REGEN);
        assertThat(KitRule.byId("nope")).isEmpty();
        assertThat(KitRule.KNOCKBACK.suggestions(Set.of("sumo", "default"))).containsExactly("default", "sumo");
    }

    @Test
    void validatesKitIds() {
        assertThat(Kit.isValidId("build-uhc_2")).isTrue();
        assertThat(Kit.isValidId("NoDebuff")).isFalse();
        assertThatThrownBy(() -> Kit.create("no debuff", "stone")).isInstanceOf(IllegalArgumentException.class);
        assertThat(Kit.create("sumo", "lead").displayName()).isEqualTo("<primary>Sumo");
    }
}

package gg.kumite.paper.storage;

import static org.assertj.core.api.Assertions.assertThat;

import gg.kumite.paper.util.BundledResources;
import java.io.IOException;
import org.junit.jupiter.api.Test;

class MigrationFilesTest {

    private final BundledResources resources = new BundledResources(getClass().getClassLoader());

    @Test
    void versionsStartAtOneAndHaveNoGaps() {
        for (int i = 0; i < Migrations.ALL.size(); i++) {
            assertThat(Migrations.ALL.get(i).version()).isEqualTo(i + 1);
        }
    }

    @Test
    void everyMigrationExistsForEveryDialectAndUsesThePrefix() throws IOException {
        for (Migration migration : Migrations.ALL) {
            for (SqlDialect dialect : SqlDialect.values()) {
                String sql = resources.read(migration.resourcePath(dialect));

                assertThat(MigrationRunner.statements(sql)).as(migration.resourcePath(dialect)).isNotEmpty()
                        .allSatisfy(statement -> assertThat(statement).contains("{prefix}"));
            }
        }
    }
}

package io.github.comdotlinux.stouch;

import static org.assertj.core.api.Assertions.assertThat;

import de.freaklamarsch.systarest.ScreenTexts.Text;
import io.github.comdotlinux.stouch.ControllerSession.Saved;
import io.github.comdotlinux.stouch.ControllerSession.Screen;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class SavedValuesTest {

    @Test
    void a_values_file_saved_before_screens_had_a_read_instant_still_loads() {
        var json = new JsonMapper();
        var saved = new Saved(Instant.parse("2026-12-05T20:50:27Z"), List.of(new Screen("Solar", "21:50", List.of())));
        String old = json.writeValueAsString(saved).replace(",\"readAt\":null", "");

        assertThat(old).doesNotContain("readAt");
        assertThat(json.readValue(old, Saved.class)).isEqualTo(saved);
        assertThat(json.readValue(old, Saved.class).screens().getFirst().readAt()).isNull();
    }

    @Test
    void a_saved_reading_loads_back_unchanged() {
        var json = new JsonMapper();
        var saved = new Saved(Instant.parse("2026-12-05T20:50:27Z"),
                List.of(new Screen("Solar", "21:50", List.of(new Text(12, 80, "Collector"), new Text(200, 80, "5,8 °C")))));

        assertThat(json.readValue(json.writeValueAsString(saved), Saved.class)).isEqualTo(saved);
    }
}

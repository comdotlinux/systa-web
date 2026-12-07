package io.github.comdotlinux.stouch;

import static org.assertj.core.api.Assertions.assertThat;

import de.freaklamarsch.systarest.ScreenTexts.Area;
import io.github.comdotlinux.stouch.MenuTour.Abort;
import io.github.comdotlinux.stouch.MenuTour.Action;
import io.github.comdotlinux.stouch.MenuTour.Done;
import io.github.comdotlinux.stouch.MenuTour.Snapshot;
import io.github.comdotlinux.stouch.MenuTour.Tap;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class MenuTourTest {

    // touch areas as recorded from the controller's menus
    static final Map<Integer, Area> HOME = Map.of(11, new Area(60, 67, 319, 95), 30, new Area(0, 0, 319, 239));
    static final Map<Integer, Area> MENU = Map.of(39, new Area(0, 7, 319, 27), 33, new Area(8, 36, 78, 106), 32,
            new Area(86, 36, 156, 106), 31, new Area(164, 36, 234, 106), 34, new Area(242, 36, 312, 106), 37,
            new Area(86, 137, 156, 207));
    // heating circuit: +/- and mode buttons that change the heating sit next to the menu button
    static final Map<Integer, Area> HEATING = Map.of(8, new Area(248, 3, 289, 30), 4, new Area(20, 108, 61, 135), 3,
            new Area(249, 108, 290, 135), 44, new Area(20, 167, 290, 195), 9, new Area(10, 210, 51, 237));
    static final Map<Integer, Area> HOT_WATER = Map.of(8, new Area(248, 3, 289, 30), 51, new Area(20, 143, 150, 201),
            52, new Area(160, 143, 290, 201), 9, new Area(10, 210, 51, 237));
    static final Map<Integer, Area> PROGRAM = Map.of(8, new Area(248, 3, 289, 30), 25, new Area(268, 210, 309, 237),
            20, new Area(170, 210, 211, 237), 1, new Area(10, 210, 51, 237));
    static final Map<Integer, Area> DAYS = Map.of(8, new Area(248, 3, 289, 30), 25, new Area(268, 210, 309, 237), 1,
            new Area(10, 210, 51, 237));
    // switching times: 23 edits them and must never be tapped
    static final Map<Integer, Area> TIMES = Map.of(8, new Area(248, 3, 289, 30), 23, new Area(268, 210, 309, 237),
            20, new Area(170, 210, 211, 237), 1, new Area(10, 210, 51, 237));
    static final Map<Integer, Area> VALUES = Map.of(8, new Area(248, 3, 289, 30), 1, new Area(10, 210, 51, 237));
    static final Map<Integer, Area> WITH_MORE = Map.of(8, new Area(248, 3, 289, 30), 18, new Area(0, 35, 319, 184),
            1, new Area(10, 210, 51, 237));
    // tank values: 5 turns to the next page, 2 back; the last page has no 5
    static final Map<Integer, Area> PAGE = Map.of(8, new Area(248, 3, 289, 30), 2, new Area(102, 210, 143, 237), 5,
            new Area(170, 210, 211, 237), 1, new Area(10, 210, 51, 237));
    static final Map<Integer, Area> LAST_PAGE = Map.of(8, new Area(248, 3, 289, 30), 2, new Area(102, 210, 143, 237),
            1, new Area(10, 210, 51, 237));
    static final Map<Integer, Area> LIST = Map.of(8, new Area(248, 3, 289, 30), 22, new Area(268, 210, 309, 237), 1,
            new Area(10, 210, 51, 237));

    /** A fake controller: which screen each button leads to. */
    static class Controller {
        String screen;
        Map<Integer, Area> buttons;
        final List<Integer> pressed = new ArrayList<>();

        Controller(String screen, Map<Integer, Area> buttons) {
            show(screen, buttons);
        }

        void show(String name, Map<Integer, Area> areas) {
            screen = name;
            buttons = areas;
        }

        void tap(int x, int y) {
            int button = buttons.entrySet().stream()
                    .filter(e -> e.getValue().xMin() <= x && x <= e.getValue().xMax() && e.getValue().yMin() <= y
                            && y <= e.getValue().yMax())
                    .mapToInt(Map.Entry::getKey).filter(id -> id != 30).findFirst().orElseThrow();
            pressed.add(button);
            switch (screen + ":" + button) {
                case "home:11", "heating:8", "times:8", "solar:8", "tank page 4:8", "boiler meter:8" ->
                    show("menu", MENU);
                case "hot water:51" -> show("program", PROGRAM);
                case "hot water:52" -> show("program", DAYS);
                case "program:20" -> show("program 2", DAYS);
                case "program:25", "program 2:25" -> show("days", DAYS);
                case "days:25" -> show("times", TIMES);
                case "menu:33" -> show("heating", HEATING);
                case "menu:32" -> show("hot water", HOT_WATER);
                case "menu:31" -> show("solar", VALUES);
                case "menu:34" -> show("tank", WITH_MORE);
                case "menu:37" -> show("boiler", WITH_MORE);
                case "tank:18" -> show("tank list", LIST);
                case "boiler:18" -> show("boiler list", LIST);
                case "tank list:22" -> show("tank values", PAGE);
                case "tank values:5" -> show("tank page 2", PAGE);
                case "tank page 2:5" -> show("tank page 3", PAGE);
                case "tank page 3:5" -> show("tank page 4", LAST_PAGE);
                case "boiler list:22" -> show("boiler meter", VALUES);
                default -> throw new AssertionError("unexpected tap on " + screen + ": " + button);
            }
        }
    }

    Instant now = Instant.parse("2026-12-05T20:00:00Z");
    final List<String> snapshots = new ArrayList<>();
    final List<Integer> tapped = new ArrayList<>(); // the button ids the taps name, for the tap log

    /** Runs the tour every 250 ms like the session worker; the controller redraws 500 ms after a tap. */
    Action run(MenuTour tour, Controller controller) {
        Instant redrawAt = null;
        int[] pending = null;
        for (int tick = 0; tick < 2000; tick++) {
            now = now.plus(Duration.ofMillis(250));
            if (pending != null && !now.isBefore(redrawAt)) {
                controller.tap(pending[0], pending[1]);
                pending = null;
            }
            Action action = tour.next(controller.buttons, controller.screen, now);
            switch (action) {
                case Tap tap -> {
                    pending = new int[] { tap.x(), tap.y() };
                    redrawAt = now.plus(Duration.ofMillis(500));
                    tapped.add(tap.button());
                }
                case Snapshot snapshot -> snapshots.add(snapshot.name() + "=" + controller.screen);
                case Done _, Abort _ -> {
                    return action;
                }
                default -> {
                }
            }
        }
        throw new AssertionError("tour never ended");
    }

    @Test
    void walks_every_value_screen_with_navigation_taps_only() {
        var controller = new Controller("home", HOME);

        assertThat(run(new MenuTour(now), controller)).isInstanceOf(Done.class);

        assertThat(controller.pressed).containsExactly(11, 33, 8, 32, 51, 25, 25, 8, 32, 51, 20, 25, 25, 8, 32, 52,
                25, 25, 8, 31, 8, 34, 18, 22, 5, 5, 5, 8, 37, 18, 22, 8);
        assertThat(tapped).isEqualTo(controller.pressed);
        assertThat(snapshots).containsExactly("Home=home", "Heating circuit=heating", "Hot water=hot water",
                "Hot water program=program", "Hot water times 1=times", "Hot water times 2=times",
                "Circulation program=program", "Circulation times=times", "Solar=solar",
                "Tank=tank", "Tank measurement=tank values", "Tank measurement 2=tank page 2",
                "Tank measurement 3=tank page 3", "Tank measurement 4=tank page 4", "Boiler=boiler",
                "Boiler meter=boiler meter");
        assertThat(controller.screen).isEqualTo("menu");
    }

    @Test
    void starts_from_the_main_menu_without_a_tap() {
        var controller = new Controller("menu", MENU);

        assertThat(run(new MenuTour(now), controller)).isInstanceOf(Done.class);

        assertThat(controller.pressed).startsWith(33, 8);
    }

    @Test
    void stops_without_tapping_on_an_unknown_screen() {
        var controller = new Controller("somewhere", VALUES);

        assertThat(run(new MenuTour(now), controller)).isInstanceOf(Abort.class);

        assertThat(controller.pressed).isEmpty();
    }

    @Test
    void repeats_a_lost_tap_once() {
        var tour = new MenuTour(now);
        var taps = new ArrayList<Tap>();
        Action action;
        do {
            now = now.plus(Duration.ofMillis(250));
            action = tour.next(HOME, "home", now); // the controller never reacts
            if (action instanceof Tap tap) {
                taps.add(tap);
            }
        } while (!(action instanceof Abort));

        assertThat(taps).hasSize(2).allMatch(t -> t.equals(taps.getFirst()));
    }

    /** Ticks until the tour taps, returns that tap; the screen is the one given. */
    Tap firstTap(MenuTour tour, Map<Integer, Area> buttons, String screen) {
        Action action;
        do {
            now = now.plus(Duration.ofMillis(250));
            action = tour.next(buttons, screen, now, now);
        } while (!(action instanceof Tap));
        return (Tap) action;
    }

    @Test
    void repeats_a_lost_tap_once_although_packets_keep_coming_and_the_screen_is_unchanged() {
        var tour = new MenuTour(now);
        var taps = new ArrayList<Tap>();
        taps.add(firstTap(tour, HOME, "home"));
        Action action;
        do {
            now = now.plus(Duration.ofMillis(250));
            action = tour.next(HOME, "home", now, now); // packets keep coming, the screen stays the same
            if (action instanceof Tap tap) {
                taps.add(tap);
            }
        } while (!(action instanceof Abort));

        assertThat(taps).hasSize(2).allMatch(t -> t.equals(taps.getFirst()));
        assertThat(((Abort) action).reason()).contains("(repeated)");
    }

    @Test
    void a_paging_tap_to_a_screen_with_the_same_buttons_is_not_repeated() {
        // the first NEXT on the hot water program only turns the page: same buttons, other texts
        var controller = new Controller("home", HOME) {
            @Override
            void tap(int x, int y) {
                if (screen.equals("program") && buttons == PROGRAM && pressed.size() == 5) {
                    pressed.add(25);
                    show("program page 2", PROGRAM);
                } else if (screen.equals("program page 2")) {
                    pressed.add(25);
                    show("times", TIMES);
                } else {
                    super.tap(x, y);
                }
            }
        };

        assertThat(run(new MenuTour(now), controller)).isInstanceOf(Done.class);

        // 11, 33, 8, 32, 51, then exactly one 25 per page (two NEXT), never a repeat on the same page
        assertThat(controller.pressed).startsWith(11, 33, 8, 32, 51, 25, 25, 8);
    }

    @Test
    void a_screen_with_other_buttons_after_the_tap_is_never_repeated_on_and_goes_through_the_button_check() {
        var tour = new MenuTour(now);
        firstTap(tour, HOME, "home"); // taps the menu button
        var taps = new ArrayList<Tap>();
        Action action;
        do {
            now = now.plus(Duration.ofMillis(250));
            action = tour.next(VALUES, "somewhere", now, now); // not the main menu, no button 33
            if (action instanceof Tap tap) {
                taps.add(tap);
            }
        } while (action instanceof MenuTour.Wait || action instanceof Tap);

        assertThat(taps).isEmpty();
        assertThat(action).isInstanceOf(Abort.class);
        assertThat(((Abort) action).reason()).contains("button 33 is not on the screen");
    }

    @Test
    void repeats_a_lost_tap_only_once_then_continues_when_the_screen_changes() {
        var controller = new Controller("home", HOME);
        var tour = new MenuTour(now);
        int taps = 0;
        Instant redrawAt = null;
        int[] pending = null;
        Action action = null;
        for (int tick = 0; tick < 2000 && !(action instanceof Done || action instanceof Abort); tick++) {
            now = now.plus(Duration.ofMillis(250));
            if (pending != null && !now.isBefore(redrawAt)) {
                if (taps == 1) { // the first tap is lost, the repeat arrives
                    pending = null;
                } else {
                    controller.tap(pending[0], pending[1]);
                    pending = null;
                }
            }
            action = tour.next(controller.buttons, controller.screen, now, now);
            if (action instanceof Tap tap) {
                taps++;
                pending = new int[] { tap.x(), tap.y() };
                redrawAt = now.plus(Duration.ofMillis(500));
            }
        }

        assertThat(action).isInstanceOf(Done.class);
        assertThat(controller.pressed).startsWith(11, 33, 8); // 11 was tapped twice but arrived once
    }

    @Test
    void stops_when_a_tap_does_not_change_the_screen() {
        var tour = new MenuTour(now);
        Action action;
        do {
            now = now.plus(Duration.ofMillis(250));
            action = tour.next(HOME, "home", now);
        } while (!(action instanceof Tap));

        do {
            now = now.plus(Duration.ofMillis(250));
            action = tour.next(HOME, "home", now); // the controller ignores the tap and its repeat
        } while (action instanceof MenuTour.Wait || action instanceof Tap);

        assertThat(action).isInstanceOf(Abort.class);
    }

    @Test
    void repeats_a_tap_hidden_by_a_clock_redraw_and_reads_the_screens_after_it_again() {
        var controller = new Controller("home", HOME);
        var tour = new MenuTour(now);
        boolean dropped = false;
        int clock = 0;
        Instant redrawAt = null;
        int[] pending = null;
        Action action = null;
        for (int tick = 0; tick < 2000 && !(action instanceof Done || action instanceof Abort); tick++) {
            now = now.plus(Duration.ofMillis(250));
            if (pending != null && !now.isBefore(redrawAt)) {
                if (!dropped && controller.screen.equals("menu") && controller.pressed.size() == 3) {
                    dropped = true; // the tap on hot water (32) gets lost, only the clock changes
                    clock++;
                } else {
                    controller.tap(pending[0], pending[1]);
                }
                pending = null;
            }
            action = tour.next(controller.buttons, controller.screen + " " + clock, now, now);
            if (action instanceof Tap tap) {
                pending = new int[] { tap.x(), tap.y() };
                redrawAt = now.plus(Duration.ofMillis(500));
            } else if (action instanceof Snapshot snapshot) {
                snapshots.add(snapshot.name() + "=" + controller.screen);
            }
        }

        assertThat(action).isInstanceOf(Done.class);
        assertThat(dropped).isTrue();
        assertThat(controller.pressed).startsWith(11, 33, 8, 32, 51);
        // the menu was first kept as "Hot water"; read again after the repeated tap
        assertThat(snapshots).contains("Hot water=menu", "Hot water=hot water");
        assertThat(snapshots.getLast()).isEqualTo("Boiler meter=boiler meter");
    }

    @Test
    void gives_up_after_two_repeats_of_a_lost_tap() {
        var tour = new MenuTour(now);
        var taps = new ArrayList<Tap>();
        Action action;
        int clock = 0;
        do {
            now = now.plus(Duration.ofMillis(250));
            if (!taps.isEmpty() && now.getNano() == 0 && now.getEpochSecond() % 2 == 0) {
                clock++; // the controller redraws its clock but never reacts to the tap
            }
            action = tour.next(HOME, "home " + clock, now, now);
            if (action instanceof Tap tap) {
                taps.add(tap);
            }
        } while (!(action instanceof Abort));

        assertThat(taps).hasSize(1 + MenuTour.LOST_TAP_REPEATS);
    }

    @Test
    void a_screen_that_does_not_settle_names_the_texts_that_keep_changing() {
        var tour = new MenuTour(now);
        Action action;
        int clock = 0;
        do {
            now = now.plus(Duration.ofMillis(250));
            action = tour.next(HOME, "Home\nClock 12:" + (10 + clock++), now, now);
        } while (!(action instanceof Abort));

        assertThat(((Abort) action).reason()).startsWith("the screen did not settle at step 0")
                .contains("last change: +Clock 12:").contains(", -Clock 12:");
        assertThat(MenuTour.changed("a\nb", "a\nc")).isEqualTo("+c, -b");
        assertThat(MenuTour.changed("a", "a")).isEmpty();
        assertThat(MenuTour.changed("", "x".repeat(300))).hasSize(120).endsWith("...");
    }

    @Test
    void a_walk_has_one_snapshot_per_read_step_of_the_route_size() {
        var controller = new Controller("home", HOME);

        run(new MenuTour(now), controller);

        // 16 reads in a route of MenuTour.size() steps: the log gets one line per read, not per tap
        assertThat(snapshots).hasSize(16);
        assertThat(MenuTour.size()).isGreaterThan(snapshots.size());
    }
}

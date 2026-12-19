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
            new Area(86, 137, 156, 207), 35, new Area(8, 137, 78, 207));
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
    // the System list (recorded 2026-12-09): one button 21 for its four rows; 20 moves the selection down, 19 up
    static final Map<Integer, Area> SYSTEM = Map.of(21, new Area(20, 36, 290, 206), 8, new Area(248, 3, 289, 30), 10,
            new Area(293, 4, 317, 28), 22, new Area(268, 210, 309, 237), 20, new Area(170, 210, 211, 237), 1,
            new Area(10, 210, 51, 237));
    static final Map<Integer, Area> FAULTS_SELECTED = Map.of(21, new Area(20, 36, 290, 206), 8,
            new Area(248, 3, 289, 30), 10, new Area(293, 4, 317, 28), 22, new Area(268, 210, 309, 237), 19,
            new Area(102, 210, 143, 237), 1, new Area(10, 210, 51, 237));
    // the fault pages: 5 turns to the next page, 2 back; the last page has no 5
    static final Map<Integer, Area> FAULT_PAGE = Map.of(8, new Area(248, 3, 289, 30), 10, new Area(293, 4, 317, 28), 2,
            new Area(102, 210, 143, 237), 5, new Area(170, 210, 211, 237), 1, new Area(10, 210, 51, 237));
    static final Map<Integer, Area> LAST_FAULT_PAGE = Map.of(8, new Area(248, 3, 289, 30), 10,
            new Area(293, 4, 317, 28), 6, new Area(268, 210, 309, 237), 2, new Area(102, 210, 143, 237), 1,
            new Area(10, 210, 51, 237));

    // the first text of each fake screen, as on the controller; the fault pages also the label below it
    static final Map<String, String> TITLES = Map.ofEntries(Map.entry("home", "Mo   7.12.2026"),
            Map.entry("menu", "Heating"), Map.entry("heating", "Heating circuit"), Map.entry("hot water", "Hot water"),
            Map.entry("program", "Hot water prog."), Map.entry("program 2", "Hot water prog."),
            Map.entry("days", "Hot water prog."), Map.entry("times", "Hot water prog."),
            Map.entry("circulation", "Circulation prog"), Map.entry("circulation times", "Circulation prog"),
            Map.entry("solar", "Solar"), Map.entry("tank", "Tank"), Map.entry("tank values", "Tank"),
            Map.entry("tank page 2", "Tank"), Map.entry("tank page 3", "Tank"), Map.entry("tank page 4", "Tank"),
            Map.entry("boiler", "Boiler"), Map.entry("boiler meter", "Boiler"), Map.entry("system", "System"),
            Map.entry("faults selected", "System"), Map.entry("sensor fault", "System\nSensor fault"),
            Map.entry("boiler fault", "System\nBoiler fault"), Map.entry("solar fault", "System\nSolar fault"),
            Map.entry("fault hot water", "System\nFault hot water"),
            Map.entry("message hot water", "System\nMessage hot water"));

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

        String title() {
            return TITLES.getOrDefault(screen, screen);
        }

        void tap(int x, int y) {
            int button = buttons.entrySet().stream()
                    .filter(e -> e.getValue().xMin() <= x && x <= e.getValue().xMax() && e.getValue().yMin() <= y
                            && y <= e.getValue().yMax())
                    .mapToInt(Map.Entry::getKey).filter(id -> id != 30).findFirst().orElseThrow();
            pressed.add(button);
            switch (screen + ":" + button) {
                case "home:11", "heating:8", "times:8", "circulation times:8", "solar:8", "tank page 4:8",
                        "boiler meter:8", "message hot water:8" ->
                    show("menu", MENU);
                case "hot water:51" -> show("program", PROGRAM);
                case "hot water:52" -> show("circulation", DAYS);
                case "circulation:25" -> show("circulation days", DAYS);
                case "circulation days:25" -> show("circulation times", TIMES);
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
                case "menu:35" -> show("system", SYSTEM);
                case "system:21" -> {
                    // rows 34 px high from y 36: Faults (its text at y 155) is the fourth, the button's middle is Monitoring
                    if (y < 138 || y > 172) {
                        throw new AssertionError("selected another row than Faults at y " + y);
                    }
                    show("faults selected", FAULTS_SELECTED);
                }
                case "faults selected:22" -> show("sensor fault", FAULT_PAGE);
                case "sensor fault:5" -> show("boiler fault", FAULT_PAGE);
                case "boiler fault:5" -> show("solar fault", FAULT_PAGE);
                case "solar fault:5" -> show("fault hot water", FAULT_PAGE);
                case "fault hot water:5" -> show("message hot water", LAST_FAULT_PAGE);
                default -> throw new AssertionError("unexpected tap on " + screen + ": " + button);
            }
        }
    }

    @Test
    void a_stop_before_the_main_menu_is_told_apart_from_one_after_it() {
        var lostOnHome = new Controller("home", HOME) {
            @Override
            void tap(int x, int y) {
            }
        };
        var tour = new MenuTour(now);
        assertThat(run(tour, lostOnHome)).isInstanceOf(Abort.class);
        assertThat(tour.beforeMenu(tour.step())).isTrue();

        var lostOnMenu = new Controller("menu", MENU) {
            @Override
            void tap(int x, int y) {
            }
        };
        var later = new MenuTour(now);
        assertThat(run(later, lostOnMenu)).isInstanceOf(Abort.class);
        assertThat(later.beforeMenu(later.step())).isFalse();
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
            Action action = tour.next(controller.buttons, controller.screen, controller.title(), now, Instant.EPOCH);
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
                25, 25, 8, 31, 8, 34, 18, 22, 5, 5, 5, 8, 37, 18, 22, 8, 35, 21, 22, 5, 5, 5, 5, 8);
        assertThat(tapped).isEqualTo(controller.pressed);
        assertThat(snapshots).containsExactly("Home=home", "Heating circuit=heating", "Hot water=hot water",
                "Hot water program=program", "Hot water times 1=times", "Hot water times 2=times",
                "Circulation program=circulation", "Circulation times=circulation times", "Solar=solar",
                "Tank=tank", "Tank measurement=tank values", "Tank measurement 2=tank page 2",
                "Tank measurement 3=tank page 3", "Tank measurement 4=tank page 4", "Boiler=boiler",
                "Boiler meter=boiler meter", "Sensor fault=sensor fault", "Boiler fault=boiler fault",
                "Solar fault=solar fault", "Fault hot water=fault hot water", "Message hot water=message hot water");
        assertThat(controller.screen).isEqualTo("menu");
    }

    @Test
    void selects_the_faults_row_at_the_recorded_tap_not_the_middle_of_the_list() {
        var controller = new Controller("menu", MENU);
        var taps = new ArrayList<Tap>();
        var tour = new MenuTour(now, 7);
        Instant redrawAt = null;
        int[] pending = null;
        Action action = null;
        for (int tick = 0; tick < 2000 && !(action instanceof Done || action instanceof Abort); tick++) {
            now = now.plus(Duration.ofMillis(250));
            if (pending != null && !now.isBefore(redrawAt)) {
                controller.tap(pending[0], pending[1]);
                pending = null;
            }
            action = tour.next(controller.buttons, controller.screen, controller.title(), now, now);
            if (action instanceof Tap tap) {
                taps.add(tap);
                pending = new int[] { tap.x(), tap.y() };
                redrawAt = now.plus(Duration.ofMillis(500));
            }
        }

        assertThat(action).isInstanceOf(Done.class);
        assertThat(taps).contains(new Tap(74, 146, 21)).contains(new Tap(268, 16, 8)); // the row; a button's middle
    }

    @Test
    void a_fault_page_with_another_label_stops_instead_of_keeping_it_under_the_wrong_name() {
        var skipsAPage = new Controller("menu", MENU) {
            @Override
            void tap(int x, int y) {
                if (screen.equals("sensor fault")) {
                    pressed.add(5);
                    show("solar fault", FAULT_PAGE); // a tap that turned two pages
                } else {
                    super.tap(x, y);
                }
            }
        };

        Action action = run(new MenuTour(now, 7), skipsAPage);

        assertThat(action).isInstanceOf(Abort.class);
        assertThat(((Abort) action).reason())
                .isEqualTo("expected \"Boiler fault\" under \"System\", the screen shows \"Solar fault\"");
        assertThat(snapshots).containsExactly("Sensor fault=sensor fault");
    }

    @Test
    void never_taps_a_recorded_row_that_lies_outside_its_list() {
        var shortList = new Controller("menu", MENU) {
            @Override
            void show(String name, Map<Integer, Area> areas) {
                // a list of two rows only: the Faults row's place is outside button 21
                super.show(name, name.equals("system") ? Map.of(21, new Area(20, 36, 290, 104), 8,
                        new Area(248, 3, 289, 30), 22, new Area(268, 210, 309, 237)) : areas);
            }
        };

        Action action = run(new MenuTour(now, 7), shortList);

        assertThat(action).isInstanceOf(Abort.class);
        assertThat(((Abort) action).reason()).isEqualTo("(74, 146) is not inside button 21");
        assertThat(shortList.pressed).containsExactly(35);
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
            action = tour.next(controller.buttons, controller.screen, controller.title(), now, now);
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
    void repeats_a_tap_hidden_by_a_clock_redraw_when_the_next_button_is_missing() {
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
                if (!dropped && controller.screen.equals("tank")) {
                    dropped = true; // the tap on the tank values (18) gets lost, only the clock changes
                    clock++;
                } else {
                    controller.tap(pending[0], pending[1]);
                }
                pending = null;
            }
            action = tour.next(controller.buttons, controller.screen + " " + clock, controller.title(), now, now);
            if (action instanceof Tap tap) {
                pending = new int[] { tap.x(), tap.y() };
                redrawAt = now.plus(Duration.ofMillis(500));
            } else if (action instanceof Snapshot snapshot) {
                snapshots.add(snapshot.name() + "=" + controller.screen);
            }
        }

        assertThat(action).isInstanceOf(Done.class);
        assertThat(dropped).isTrue();
        assertThat(controller.pressed).containsSubsequence(34, 18, 22, 5);
        assertThat(snapshots).contains("Tank=tank", "Tank measurement=tank values");
        assertThat(snapshots.getLast()).isEqualTo("Message hot water=message hot water");
    }

    @Test
    void a_lost_tap_before_a_read_stops_instead_of_keeping_the_menu_as_heating_circuit() {
        var tour = new MenuTour(now);
        Tap tap = firstTap(tour, MENU, "menu"); // on the main menu: no tap to reach it, then 33
        assertThat(tap.button()).isEqualTo(33);

        Action action;
        do {
            now = now.plus(Duration.ofMillis(250));
            // the tap is lost, but the menu redraws: still the main menu, whose first text is "Heating"
            action = tour.next(MENU, "menu redrawn", "Heating", now, now);
            assertThat(action).isNotInstanceOf(Snapshot.class);
        } while (action instanceof MenuTour.Wait);

        assertThat(action).isInstanceOf(Abort.class);
        assertThat(((Abort) action).reason()).isEqualTo("expected \"Heating circuit\", the screen shows \"Heating\"");
    }

    @Test
    void an_empty_screen_after_connecting_is_not_settled_and_the_home_screen_is_read_once_drawn() {
        var tour = new MenuTour(now);

        now = now.plusMillis(1100);
        assertThat(tour.next(Map.of(), "", "", now, now)).isInstanceOf(MenuTour.Wait.class);
        now = now.plusMillis(250);
        assertThat(tour.next(HOME, "home", now, now)).isInstanceOf(MenuTour.Wait.class); // just drawn
        now = now.plusMillis(1000);
        assertThat(tour.next(HOME, "home", now, now)).isEqualTo(new Snapshot("Home"));
    }

    @Test
    void a_screen_that_stays_empty_stops_with_nothing_drawn() {
        var tour = new MenuTour(now);
        Action action;
        do {
            now = now.plus(Duration.ofMillis(250));
            action = tour.next(Map.of(), "", "", now, now);
        } while (action instanceof MenuTour.Wait);

        assertThat(action).isInstanceOf(Abort.class);
        assertThat(((Abort) action).reason()).startsWith("nothing drawn at step 0 after 15 s");
    }

    @Test
    void a_walk_from_a_later_section_goes_straight_there_from_the_main_menu_and_reads_only_the_rest() {
        var controller = new Controller("home", HOME);
        int solar = 4;
        assertThat(MenuTour.sectionName(solar)).isEqualTo("Solar");

        assertThat(run(new MenuTour(now, solar), controller)).isInstanceOf(Done.class);

        assertThat(controller.pressed).containsExactly(11, 31, 8, 34, 18, 22, 5, 5, 5, 8, 37, 18, 22, 8, 35, 21, 22,
                5, 5, 5, 5, 8);
        assertThat(snapshots).containsExactly("Home=home", "Solar=solar", "Tank=tank",
                "Tank measurement=tank values", "Tank measurement 2=tank page 2", "Tank measurement 3=tank page 3",
                "Tank measurement 4=tank page 4", "Boiler=boiler", "Boiler meter=boiler meter",
                "Sensor fault=sensor fault", "Boiler fault=boiler fault", "Solar fault=solar fault",
                "Fault hot water=fault hot water", "Message hot water=message hot water");
    }

    @Test
    void steps_count_in_the_whole_walk_and_a_prelude_step_belongs_to_the_section_the_walk_starts_with() {
        var tour = new MenuTour(now, 4);

        assertThat(tour.section(0)).isEqualTo(4); // before the first step
        assertThat(tour.section(2)).isEqualTo(4); // the prelude: home to the main menu
        assertThat(tour.section(28)).isEqualTo(4); // 31 on the main menu
        assertThat(tour.section(29)).isEqualTo(4); // reads "Solar"
        assertThat(tour.section(31)).isEqualTo(5); // 34 on the main menu: Tank
        assertThat(tour.section(48)).isEqualTo(6); // back to the main menu after the boiler meter
        assertThat(tour.section(49)).isEqualTo(7); // 35 on the main menu: Faults
        assertThat(tour.section(MenuTour.size())).isEqualTo(7); // back to the main menu after the last fault page
        assertThat(MenuTour.size()).isEqualTo(61);
        assertThat(MenuTour.sectionName(7)).isEqualTo("Faults");
        assertThat(new MenuTour(now).section(3)).isEqualTo(0); // 33 on the main menu: Heating
        assertThat(MenuTour.sections()).isEqualTo(8);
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
    void the_same_texts_drawn_again_in_another_order_do_not_keep_the_screen_from_settling() {
        var tour = new MenuTour(now);
        Action action;
        int redraws = 0;
        do {
            now = now.plus(Duration.ofMillis(250));
            action = tour.next(HOME, redraws++ % 2 == 0 ? "Home\nClock 12:10" : "Clock 12:10\nHome", now, now);
        } while (!(action instanceof Tap) && !(action instanceof Abort));

        assertThat(action).isInstanceOf(Tap.class);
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
        // the display can keep an old text below a new one at the same place: a repeated line is a change too
        assertThat(MenuTour.changed("a\nb\n", "a\nb\nb\n")).isEqualTo("+b");
    }

    @Test
    void a_walk_has_one_snapshot_per_read_step_of_the_route_size() {
        var controller = new Controller("home", HOME);

        run(new MenuTour(now), controller);

        // 21 reads in a route of MenuTour.size() steps: the log gets one line per read, not per tap
        assertThat(snapshots).hasSize(21);
        assertThat(MenuTour.size()).isGreaterThan(snapshots.size());
    }

    @Test
    void a_short_walk_reads_tank_boiler_and_the_fault_pages_in_20_taps() {
        var controller = new Controller("home", HOME);
        assertThat(MenuTour.reads(0, false)).isEqualTo(5);
        assertThat(MenuTour.sectionName(5)).isEqualTo("Tank");

        assertThat(run(new MenuTour(now, 5, false), controller)).isInstanceOf(Done.class);

        // 20 taps instead of 40: to the menu, Tank 7, Boiler 4, Faults 8
        assertThat(controller.pressed).containsExactly(11, 34, 18, 22, 5, 5, 5, 8, 37, 18, 22, 8, 35, 21, 22, 5, 5,
                5, 5, 8);
        assertThat(snapshots).containsExactly("Home=home", "Tank=tank",
                "Tank measurement=tank values", "Tank measurement 2=tank page 2", "Tank measurement 3=tank page 3",
                "Tank measurement 4=tank page 4", "Boiler=boiler", "Boiler meter=boiler meter",
                "Sensor fault=sensor fault", "Boiler fault=boiler fault", "Solar fault=solar fault",
                "Fault hot water=fault hot water", "Message hot water=message hot water");
        assertThat(controller.screen).isEqualTo("menu");
    }

    @Test
    void a_short_walk_told_to_start_with_a_section_it_leaves_out_goes_on_with_the_next_one_it_reads() {
        var controller = new Controller("home", HOME);

        assertThat(run(new MenuTour(now, 3, false), controller)).isInstanceOf(Done.class); // 3: Circulation

        assertThat(controller.pressed).startsWith(11, 34).hasSize(20);
        assertThat(MenuTour.reads(0, true)).isZero();
        assertThat(MenuTour.reads(4, false)).isEqualTo(5); // Solar is left out: Tank
        assertThat(MenuTour.reads(6, false)).isEqualTo(6); // Boiler is read
        assertThat(MenuTour.reads(7, false)).isEqualTo(7);
        assertThat(MenuTour.reads(MenuTour.sections(), false)).isEqualTo(MenuTour.sections());
    }
}

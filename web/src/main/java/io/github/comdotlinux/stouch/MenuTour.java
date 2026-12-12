package io.github.comdotlinux.stouch;

import de.freaklamarsch.systarest.ScreenTexts.Area;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

/**
 * One walk through the controller's value screens, with navigation taps only. Every tap goes to a button id recorded
 * from the real menus (see {@link #ROUTE}), and only when the settled screen has that button; anything unexpected
 * aborts the walk without another tap.
 */
final class MenuTour {

    sealed interface Action {
    }

    record Wait() implements Action {
    }

    /** Taps (x, y) inside the button with this id, mostly its middle. */
    record Tap(int x, int y, int button) implements Action {
    }

    /** The settled screen shows the values of {@code name}: keep a picture of it. */
    record Snapshot(String name) implements Action {
    }

    record Done() implements Action {
    }

    record Abort(String reason) implements Action {
    }

    private sealed interface Step {
    }

    /** Taps the middle of the button with this id, or (x, y) when given, which must lie inside it. */
    private record Press(int button, int x, int y) implements Step {
        Press(int button) {
            this(button, -1, -1);
        }
    }

    /**
     * Keeps the screen as {@code name} when its first text is exactly {@code title}, and its second {@code label} when
     * given (pages with the same title).
     */
    private record Read(String name, String title, String label) implements Step {
        Read(String name, String title) {
            this(name, title, null);
        }
    }

    /** Keeps the home screen (room and outside temperature) when the tour starts there. */
    private record ReadHome() implements Step {
    }

    /** Opens the main menu from the home screen, or does nothing when the main menu is already shown. */
    private record ToMenu() implements Step {
    }

    // button ids from the controller's menus, recorded 2026-12-05 (SystaComfort II, V2.16.1)
    private static final int HOME_MENU = 11;
    private static final int HOME_SCREEN = 30;
    private static final int MENU_HEATING = 33;
    private static final int MENU_HOT_WATER = 32;
    private static final int MENU_SOLAR = 31;
    private static final int MENU_TANK = 34;
    private static final int MENU_BOILER = 37;
    private static final int MENU_SYSTEM = 35;
    private static final int TO_MENU = 8; // top right, back to the main menu
    private static final int MORE = 18; // the value area of tank and boiler, opens their sub-menu
    private static final int OPEN = 22; // bottom right, opens the selected sub-menu entry
    private static final int HOT_WATER_PROGRAM = 51;
    private static final int CIRCULATION_PROGRAM = 52;
    private static final int DOWN = 20; // bottom middle, selects the next day group of a program
    private static final int NEXT = 25; // bottom right on program screens: days, then their switching times
    private static final int NEXT_PAGE = 5; // bottom middle on the tank values (recorded 2026-12-06): the next page
    // the System list (recorded 2026-12-09): one button for its rows Settings, Language, Monitoring, Faults, whose
    // middle is Monitoring; the owner's tap that selected Faults
    private static final Press SELECT_FAULTS = new Press(21, 74, 146);
    // never tapped: 23 (edit times on the switching-time screen), 3/4/43/44 (room target and mode)

    /**
     * A part of the walk: from the main menu through some value screens back to it. {@code always}: a short walk
     * reads it too; only Faults, whose pages the live values lack. The others hold only settings and values that also
     * come live (compared offline, last on 2026-12-11), and only a whole walk reads them. So do Boiler and Tank,
     * whose pressure and menu-only values (heating water S1, both flows, the hot water outlet) the live values lack
     * too: the owner's decisions (2026-12-11), once a day is enough for them.
     */
    private record Section(String name, boolean always, List<Step> steps) {
    }

    /** Reaches the main menu; every walk starts with it. */
    private static final List<Step> PRELUDE = List.of(new ReadHome(), new ToMenu());

    // titles: the first text of each screen, seen on the controller (values file and tap log, 2026-12-07); the fault
    // pages all start with "System", their label below it tells them apart (recorded 2026-12-09)
    private static final List<Section> SECTIONS = List.of(
            new Section("Heating", false, List.of(new Press(MENU_HEATING), new Read("Heating circuit", "Heating circuit"),
                    new Press(TO_MENU))),
            new Section("Hot water", false, List.of(new Press(MENU_HOT_WATER), new Read("Hot water", "Hot water"),
                    new Press(HOT_WATER_PROGRAM), new Read("Hot water program", "Hot water prog."), new Press(NEXT),
                    new Press(NEXT), new Read("Hot water times 1", "Hot water prog."), new Press(TO_MENU))),
            new Section("Hot water times 2", false, List.of(new Press(MENU_HOT_WATER), new Press(HOT_WATER_PROGRAM),
                    new Press(DOWN), new Press(NEXT), new Press(NEXT), new Read("Hot water times 2", "Hot water prog."),
                    new Press(TO_MENU))),
            new Section("Circulation", false, List.of(new Press(MENU_HOT_WATER), new Press(CIRCULATION_PROGRAM),
                    new Read("Circulation program", "Circulation prog"), new Press(NEXT), new Press(NEXT),
                    new Read("Circulation times", "Circulation prog"), new Press(TO_MENU))),
            new Section("Solar", false, List.of(new Press(MENU_SOLAR), new Read("Solar", "Solar"), new Press(TO_MENU))),
            new Section("Tank", false, List.of(new Press(MENU_TANK), new Read("Tank", "Tank"), new Press(MORE),
                    new Press(OPEN), new Read("Tank measurement", "Tank"), new Press(NEXT_PAGE),
                    new Read("Tank measurement 2", "Tank"), new Press(NEXT_PAGE), new Read("Tank measurement 3", "Tank"),
                    new Press(NEXT_PAGE), new Read("Tank measurement 4", "Tank"), new Press(TO_MENU))),
            new Section("Boiler", false, List.of(new Press(MENU_BOILER), new Read("Boiler", "Boiler"), new Press(MORE),
                    new Press(OPEN), new Read("Boiler meter", "Boiler"), new Press(TO_MENU))),
            // last: a fault page that fails never keeps the value sections from being read
            new Section("Faults", true, List.of(new Press(MENU_SYSTEM), SELECT_FAULTS, new Press(OPEN),
                    new Read("Sensor fault", "System", "Sensor fault"), new Press(NEXT_PAGE),
                    new Read("Boiler fault", "System", "Boiler fault"), new Press(NEXT_PAGE),
                    new Read("Solar fault", "System", "Solar fault"), new Press(NEXT_PAGE),
                    new Read("Fault hot water", "System", "Fault hot water"), new Press(NEXT_PAGE),
                    new Read("Message hot water", "System", "Message hot water"), new Press(TO_MENU))));

    /** The whole walk: the prelude, then every section. Step numbers count in it, also when a walk skips sections. */
    private static final List<Step> ROUTE = Stream.concat(PRELUDE.stream(),
            SECTIONS.stream().flatMap(s -> s.steps().stream())).toList();

    /** A screen counts as drawn when it has not changed for this long. */
    static final Duration SETTLE = Duration.ofSeconds(1);
    /**
     * A tap travels as one UDP packet and can get lost; a controller normally answers within 270-800 ms. It is
     * repeated once when the screen has not changed at all this long after it, whether or not packets keep arriving
     * (live values that do not change the texts). Any change of the screen counts as the answer, and the next
     * step's button check decides whether it is the expected one.
     */
    static final Duration RETAP = Duration.ofSeconds(3);
    /** Longest wait for a screen to settle; the update screen after connecting never does. */
    static final Duration STEP_TIMEOUT = Duration.ofSeconds(15);
    /**
     * A tap can also get lost while the controller keeps sending (a clock redraw), which looks like a screen change.
     * When the next button is missing but the screen still has exactly the buttons it had at the tap, the tap is
     * repeated, at most this often, and the steps after it run again.
     */
    static final int LOST_TAP_REPEATS = 2;

    private final int first; // the section this walk starts with after the prelude
    private final boolean whole; // reads every section from first on; a short walk only those marked always
    private int next;
    private String lastScreen = "";
    private String previousScreen = ""; // the screen before lastScreen, to tell what keeps changing
    private boolean tapped; // the last tap has not changed the screen yet
    private Tap lastTap;
    private Instant tappedAt;
    private boolean retapped;
    private Instant changedAt;
    private Instant stepStarted;
    private int changes; // screen changes since the step started, for the abort message
    private Set<Integer> buttonsAtTap = Set.of();
    private int stepAfterTap;
    private int lostTapRepeats;
    private boolean menuReached; // a settled screen showed the main menu

    MenuTour(Instant now) {
        this(now, 0);
    }

    /** A walk that reads the sections from {@code first} on: those before it were read (or given up) already. */
    MenuTour(Instant now, int first) {
        this(now, first, true);
    }

    /** A short walk ({@code whole} false) leaves out the sections whose values the session has without the menus. */
    MenuTour(Instant now, int first, boolean whole) {
        this.first = first;
        this.whole = whole;
        changedAt = now;
        stepStarted = now;
    }

    /** The index in {@link #ROUTE} of the first step of section {@code section}. */
    private static int start(int section) {
        return PRELUDE.size() + SECTIONS.subList(0, section).stream().mapToInt(s -> s.steps().size()).sum();
    }

    /**
     * The section that step number {@code step} (as {@link #step()} and the abort messages count) belongs to; a step
     * of the prelude belongs to the section this walk was going to read.
     */
    int section(int step) {
        int index = step - 1;
        int section = first;
        while (section + 1 < SECTIONS.size() && index >= start(section + 1)) {
            section++;
        }
        return section;
    }

    /**
     * Whether a stop at {@code step} came before the walk reached the main menu (the prelude, or the first section's
     * first tap still on the home screen). A later step can only be reached from the main menu.
     */
    boolean beforeMenu(int step) {
        return !menuReached && step <= start(first) + 1;
    }

    /** The number of the step the tour is at, counted from 1; 0 before the first. The abort messages use it too. */
    int step() {
        return next;
    }

    /** How many sections a whole walk reads. */
    static int sections() {
        return SECTIONS.size();
    }

    /** The first section from {@code section} on that a walk reads, {@link #sections()} when it reads no more. */
    static int reads(int section, boolean whole) {
        while (!whole && section < SECTIONS.size() && !SECTIONS.get(section).always()) {
            section++;
        }
        return section;
    }

    /** The name of section {@code section} for the log, such as "Solar". */
    static String sectionName(int section) {
        return SECTIONS.get(section).name();
    }

    /** The number of steps of a whole walk, for "step 5 of 52". */
    static int size() {
        return ROUTE.size();
    }

    /** The lines that differ between two screen descriptions ({@code +new, -gone}), at most 120 characters. */
    static String changed(String before, String after) {
        // counts repeated lines: the display can keep an old text below a new one at the same place
        List<String> gone = new ArrayList<>(before.lines().toList());
        StringBuilder out = new StringBuilder();
        after.lines().filter(l -> !gone.remove(l)).forEach(l -> out.append(out.isEmpty() ? "" : ", ").append('+').append(l.strip()));
        gone.forEach(l -> out.append(out.isEmpty() ? "" : ", ").append('-').append(l.strip()));
        return out.length() <= 120 ? out.toString() : out.substring(0, 117) + "...";
    }

    /**
     * @param buttons the touch areas on the screen by button id
     * @param screen  anything that changes whenever the screen changes, such as {@code ScreenTexts.describe}
     */
    Action next(Map<Integer, Area> buttons, String screen, Instant now) {
        return next(buttons, screen, now, Instant.EPOCH);
    }

    Action next(Map<Integer, Area> buttons, String screen, Instant now, Instant lastPacket) {
        return next(buttons, screen, screen, now, lastPacket);
    }

    /**
     * @param texts      the texts of the screen in reading order, one per line; a read checks the first (the title)
     *                   and the second (the label)
     * @param lastPacket when the controller last sent anything
     */
    Action next(Map<Integer, Area> buttons, String screen, String texts, Instant now, Instant lastPacket) {
        String title = texts.lines().findFirst().orElse("");
        String label = texts.lines().skip(1).findFirst().orElse("");
        // the controller draws unchanged texts again (seen 2026-12-09 and 2026-12-11, twice a second), which moves
        // them in the display's tree and so in the description: the same lines in another order are the same screen
        screen = screen.lines().sorted().collect(Collectors.joining("\n"));
        if (!screen.equals(lastScreen)) {
            previousScreen = lastScreen;
            lastScreen = screen;
            changedAt = now;
            tapped = false;
            changes++;
        }
        if (tapped && !retapped && now.isAfter(tappedAt.plus(RETAP))) {
            // any change of the screen clears `tapped`, so the screen is byte-identical to the one at the tap: the
            // controller never got the tap and the same button is still there
            retapped = true;
            return lastTap;
        }
        // an empty screen (the new session's display before the controller draws) is never settled
        if (tapped || now.isBefore(changedAt.plus(SETTLE)) || buttons.isEmpty()) {
            if (!now.isAfter(stepStarted.plus(STEP_TIMEOUT))) {
                return new Wait();
            }
            // tells a lost tap (weak WiFi) from a screen that keeps changing (or a host too slow to keep up)
            return new Abort(tapped
                    ? "the screen did not change after the tap at step " + next + (retapped ? " (repeated)" : "")
                            + ", last packet " + Duration.between(lastPacket, now).toMillis() + " ms ago"
                    : buttons.isEmpty() ? "nothing drawn at step " + next + " after "
                            + Duration.between(stepStarted, now).toSeconds() + " s"
                    : "the screen did not settle at step " + next + ", " + changes + " changes in "
                            + Duration.between(stepStarted, now).toSeconds() + " s, last change: "
                            + changed(previousScreen, lastScreen));
        }
        if (buttons.containsKey(MENU_HEATING)) {
            menuReached = true;
        }
        if (next == PRELUDE.size()) {
            next = start(first); // on the main menu: straight to the first section to read
        }
        // every section starts and ends on the main menu: a short walk goes on with the next one it reads
        for (int section = first; !whole && section < SECTIONS.size(); section++) {
            if (next == start(section)) {
                next = start(reads(section, false));
            }
        }
        if (next == ROUTE.size()) {
            return new Done();
        }
        Step step = ROUTE.get(next++);
        stepStarted = now;
        changes = 0;
        return switch (step) {
            // the menu's first text is "Heating": a lost tap can leave it where "Heating circuit" is expected
            case Read read when !read.title().equals(title) ->
                    new Abort("expected \"" + read.title() + "\", the screen shows \"" + title + "\"");
            case Read read when read.label() != null && !read.label().equals(label) -> new Abort("expected \""
                    + read.label() + "\" under \"" + title + "\", the screen shows \"" + label + "\"");
            case Read read -> new Snapshot(read.name());
            case ReadHome _ when buttons.containsKey(HOME_SCREEN) && buttons.containsKey(HOME_MENU) ->
                    new Snapshot("Home");
            case ReadHome _ -> next(buttons, screen, texts, now, lastPacket);
            case ToMenu _ when buttons.containsKey(MENU_HEATING) -> next(buttons, screen, texts, now, lastPacket);
            case ToMenu _ when buttons.containsKey(HOME_SCREEN) && buttons.containsKey(HOME_MENU) ->
                    tap(buttons, new Press(HOME_MENU), now);
            case ToMenu _ when tapLost(buttons) -> repeatTap(buttons, now);
            case ToMenu _ -> new Abort("not on the home screen or the main menu");
            case Press press when buttons.containsKey(press.button()) && press.x() >= 0
                    && !inside(buttons.get(press.button()), press.x(), press.y()) ->
                    new Abort("(" + press.x() + ", " + press.y() + ") is not inside button " + press.button());
            case Press press when buttons.containsKey(press.button()) -> tap(buttons, press, now);
            case Press _ when tapLost(buttons) -> repeatTap(buttons, now);
            case Press press -> new Abort("button " + press.button() + " is not on the screen, only "
                    + new TreeSet<>(buttons.keySet()));
        };
    }

    /** The screen still has the same buttons as when the last tap went out: the controller never got it. */
    private boolean tapLost(Map<Integer, Area> buttons) {
        return lastTap != null && lostTapRepeats < LOST_TAP_REPEATS && buttons.keySet().equals(buttonsAtTap);
    }

    private Tap repeatTap(Map<Integer, Area> buttons, Instant now) {
        lostTapRepeats++;
        next = stepAfterTap; // the screens read since then were the old one: read them again
        buttonsAtTap = Set.copyOf(buttons.keySet());
        tapped = true;
        tappedAt = now;
        retapped = false;
        return lastTap;
    }

    private static boolean inside(Area area, int x, int y) {
        return area.xMin() <= x && x <= area.xMax() && area.yMin() <= y && y <= area.yMax();
    }

    /** Taps the button of {@code press}, then waits for the screen to change and settle again. */
    private Tap tap(Map<Integer, Area> buttons, Press press, Instant now) {
        buttonsAtTap = Set.copyOf(buttons.keySet());
        stepAfterTap = next;
        tapped = true;
        tappedAt = now;
        retapped = false;
        Area area = buttons.get(press.button());
        return lastTap = press.x() >= 0 ? new Tap(press.x(), press.y(), press.button())
                : new Tap((area.xMin() + area.xMax()) / 2, (area.yMin() + area.yMax()) / 2, press.button());
    }
}

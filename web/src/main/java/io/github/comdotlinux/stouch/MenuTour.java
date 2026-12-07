package io.github.comdotlinux.stouch;

import de.freaklamarsch.systarest.ScreenTexts.Area;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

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

    /** Taps the middle of the button with this id. */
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

    /** Taps the button with this id. */
    private record Press(int button) implements Step {
    }

    private record Read(String name) implements Step {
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
    private static final int TO_MENU = 8; // top right, back to the main menu
    private static final int MORE = 18; // the value area of tank and boiler, opens their sub-menu
    private static final int OPEN = 22; // bottom right, opens the selected sub-menu entry
    private static final int HOT_WATER_PROGRAM = 51;
    private static final int CIRCULATION_PROGRAM = 52;
    private static final int DOWN = 20; // bottom middle, selects the next day group of a program
    private static final int NEXT = 25; // bottom right on program screens: days, then their switching times
    private static final int NEXT_PAGE = 5; // bottom middle on the tank values (recorded 2026-12-06): the next page
    // never tapped: 23 (edit times on the switching-time screen), 3/4/43/44 (room target and mode)

    private static final List<Step> ROUTE = List.of(new ReadHome(), new ToMenu(),
            new Press(MENU_HEATING), new Read("Heating circuit"), new Press(TO_MENU),
            new Press(MENU_HOT_WATER), new Read("Hot water"),
            new Press(HOT_WATER_PROGRAM), new Read("Hot water program"), new Press(NEXT), new Press(NEXT),
            new Read("Hot water times 1"), new Press(TO_MENU),
            new Press(MENU_HOT_WATER), new Press(HOT_WATER_PROGRAM), new Press(DOWN), new Press(NEXT), new Press(NEXT),
            new Read("Hot water times 2"), new Press(TO_MENU),
            new Press(MENU_HOT_WATER), new Press(CIRCULATION_PROGRAM), new Read("Circulation program"),
            new Press(NEXT), new Press(NEXT), new Read("Circulation times"), new Press(TO_MENU),
            new Press(MENU_SOLAR), new Read("Solar"), new Press(TO_MENU),
            new Press(MENU_TANK), new Read("Tank"), new Press(MORE), new Press(OPEN), new Read("Tank measurement"),
            new Press(NEXT_PAGE), new Read("Tank measurement 2"), new Press(NEXT_PAGE), new Read("Tank measurement 3"),
            new Press(NEXT_PAGE), new Read("Tank measurement 4"), new Press(TO_MENU),
            new Press(MENU_BOILER), new Read("Boiler"), new Press(MORE), new Press(OPEN), new Read("Boiler meter"),
            new Press(TO_MENU));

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

    MenuTour(Instant now) {
        changedAt = now;
        stepStarted = now;
    }

    /** The number of the step the tour is at, counted from 1; 0 before the first. The abort messages use it too. */
    int step() {
        return next;
    }

    /** The number of steps of a whole walk, for "step 5 of 52". */
    static int size() {
        return ROUTE.size();
    }

    /** The lines that differ between two screen descriptions ({@code +new, -gone}), at most 120 characters. */
    static String changed(String before, String after) {
        Set<String> was = Set.copyOf(before.lines().toList());
        Set<String> is = Set.copyOf(after.lines().toList());
        StringBuilder out = new StringBuilder();
        after.lines().filter(l -> !was.contains(l)).forEach(l -> out.append(out.isEmpty() ? "" : ", ").append('+').append(l.strip()));
        before.lines().filter(l -> !is.contains(l)).forEach(l -> out.append(out.isEmpty() ? "" : ", ").append('-').append(l.strip()));
        return out.length() <= 120 ? out.toString() : out.substring(0, 117) + "...";
    }

    /**
     * @param buttons the touch areas on the screen by button id
     * @param screen  anything that changes whenever the screen changes, such as {@code ScreenTexts.describe}
     */
    Action next(Map<Integer, Area> buttons, String screen, Instant now) {
        return next(buttons, screen, now, Instant.EPOCH);
    }

    /** @param lastPacket when the controller last sent anything */
    Action next(Map<Integer, Area> buttons, String screen, Instant now, Instant lastPacket) {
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
        if (tapped || now.isBefore(changedAt.plus(SETTLE))) {
            if (!now.isAfter(stepStarted.plus(STEP_TIMEOUT))) {
                return new Wait();
            }
            // tells a lost tap (weak WiFi) from a screen that keeps changing (or a host too slow to keep up)
            return new Abort(tapped
                    ? "the screen did not change after the tap at step " + next + (retapped ? " (repeated)" : "")
                            + ", last packet " + Duration.between(lastPacket, now).toMillis() + " ms ago"
                    : "the screen did not settle at step " + next + ", " + changes + " changes in "
                            + Duration.between(stepStarted, now).toSeconds() + " s, last change: "
                            + changed(previousScreen, lastScreen));
        }
        if (next == ROUTE.size()) {
            return new Done();
        }
        Step step = ROUTE.get(next++);
        stepStarted = now;
        changes = 0;
        return switch (step) {
            case Read read -> new Snapshot(read.name());
            case ReadHome _ when buttons.containsKey(HOME_SCREEN) && buttons.containsKey(HOME_MENU) ->
                    new Snapshot("Home");
            case ReadHome _ -> next(buttons, screen, now, lastPacket);
            case ToMenu _ when buttons.containsKey(MENU_HEATING) -> next(buttons, screen, now, lastPacket);
            case ToMenu _ when buttons.containsKey(HOME_SCREEN) && buttons.containsKey(HOME_MENU) ->
                    tap(buttons, HOME_MENU, now);
            case ToMenu _ when tapLost(buttons) -> repeatTap(buttons, now);
            case ToMenu _ -> new Abort("not on the home screen or the main menu");
            case Press press when buttons.containsKey(press.button()) -> tap(buttons, press.button(), now);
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

    /** Taps the middle of button {@code id}, then waits for the screen to change and settle again. */
    private Tap tap(Map<Integer, Area> buttons, int id, Instant now) {
        buttonsAtTap = Set.copyOf(buttons.keySet());
        stepAfterTap = next;
        tapped = true;
        tappedAt = now;
        retapped = false;
        Area area = buttons.get(id);
        return lastTap = new Tap((area.xMin() + area.xMax()) / 2, (area.yMin() + area.yMax()) / 2, id);
    }
}

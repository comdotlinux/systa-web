package io.github.comdotlinux.stouch.ui;

import com.vaadin.browserless.BrowserlessUIContext;
import com.vaadin.browserless.ExecutedJavaScript;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.icon.SvgIcon;
import com.vaadin.flow.component.notification.NotificationLocator;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.internal.StateNode;
import com.vaadin.flow.internal.change.NodeAttachChange;
import com.vaadin.flow.server.WrappedSession;
import io.github.comdotlinux.People;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.stream.Stream;

/** Where things are on {@link ScreenView}. Returns what a resident sees, never components. */
class HeatingPage {

    private final BrowserlessUIContext window;

    HeatingPage(BrowserlessUIContext window) {
        this.window = window;
    }

    void open(Locale language) {
        window.navigate(ScreenView.class);
        window.getUI().setLocale(language); // the browser's stored choice never arrives without a browser
        refresh();
    }

    /** Delivers the signal changes other residents or the controller made meanwhile. */
    void refresh() {
        window.runPendingSignalsTasks();
    }

    /**
     * Delivers signal changes until {@code shown} holds, at most 2 s: another window's change reaches this one through
     * an executor, and under a loaded build it can take longer than the 100 ms {@link #refresh} waits.
     */
    void refreshUntil(java.util.function.BooleanSupplier shown) {
        long end = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(2);
        window.runPendingSignalsTasks();
        while (!shown.getAsBoolean() && System.nanoTime() < end) {
            window.runPendingSignalsTasks();
        }
    }

    /** Every node of the page now, after a push sent what was pending; compare with {@link #newNodesSince} later. */
    java.util.Set<StateNode> nodes() {
        var tree = window.getUI().getInternals().getStateTree();
        tree.collectChanges(change -> {
        });
        java.util.Set<StateNode> nodes = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        tree.getRootNode().visitNodeTree(nodes::add);
        return nodes;
    }

    /** How many nodes the next push would send that were not on the page before: what an unwatched page piles up. */
    long newNodesSince(java.util.Set<StateNode> before) {
        var added = new long[1];
        window.getUI().getInternals().getStateTree().collectChanges(change -> {
            if (change instanceof NodeAttachChange && !before.contains(change.getNode())) {
                added[0]++;
            }
        });
        return added[0];
    }

    /** The browser's last heartbeat came this many heartbeat intervals ago: a closed tab sends none. */
    void lastHeartbeat(double intervalsAgo) {
        var ui = window.getUI();
        long interval = ui.getSession().getConfiguration().getHeartbeatInterval();
        ui.getInternals().setLastHeartbeatTimestamp(System.currentTimeMillis() - (long) (intervalsAgo * interval * 1000));
    }

    /** What the page's own check does every minute; returns the page, which may be closed by it. */
    ScreenView minutePasses() {
        var view = (ScreenView) window.getCurrentView();
        window.getUI().accessSynchronously(view::closeIfGone);
        return view;
    }

    boolean isClosed() {
        return window.getUI().isClosing();
    }

    // header

    /** What the browser tells the page on load: whether this browser answered "Later" before. */
    void browserWasAskedForAName(boolean asked) {
        ((ScreenView) window.getCurrentView()).nameAsked(asked);
    }

    boolean asksForAName() {
        return window.findDialog().withClassName("name-dialog").exists();
    }

    void typesName(String name) {
        window.findTextField().component().setValue(name); // as the browser sends it, maxlength or not
    }

    void savesName() {
        window.findButton().withText("Save").click();
    }

    String dialogTitle() {
        return window.findDialog().withClassName("name-dialog").component().getHeaderTitle();
    }

    void answersLater() {
        window.findButton().withText("Later").click();
    }

    /** The name field's error, or "" while it has none. */
    String nameError() {
        var field = window.findTextField().component();
        return field.isInvalid() ? field.getErrorMessage() : "";
    }

    /** "Hello Anna", or "" when the page greets nobody. */
    String greeting() {
        var hello = window.findSpan().withClassName("hello");
        return hello.exists() ? hello.component().getText() : "";
    }

    String status() {
        return window.findSpan().withClassName("status").component().getText();
    }

    boolean statusHasClass(String name) {
        return window.findSpan().withClassName("status").component().hasClassName(name);
    }

    boolean barHasClass(String name) {
        return window.findDiv().withClassName("bar").component().hasClassName(name);
    }

    boolean showsTheOfficialAppNote() {
        return window.findSpan().withClassName("app-note").exists();
    }

    boolean showsLastRead() {
        return window.findSpan().withClassName("last-read").exists();
    }

    String ago() {
        return window.findSpan().withClassName("ago").component().getText();
    }

    String lastRead() {
        return window.findSpan().withClassName("last-read").component().getText();
    }

    /** The time of the live values in the top card. */
    String liveTime() {
        return window.findSpan().withClassName("live-at").component().getText();
    }

    boolean showsLiveTime() {
        var live = window.findSpan().withClassName("live-at");
        return live.exists() && live.component().isVisible();
    }

    boolean showsText(String text) {
        return window.findSpan().withTextContaining(text).exists();
    }

    /** The controller's title on the top card's second line. */
    String controllerTitle() {
        return window.findDiv().withClassName("controller-row").component().getChildren().findFirst().orElseThrow()
                .getElement().getTextRecursively();
    }

    /** The controller's own facts in the top card, each as "label value" or just the value, such as "Room 21,5 °C". */
    java.util.List<String> controllerFacts() {
        return window.findSpan().withClassName("fact").components().stream()
                .map(fact -> fact.getChildren().map(c -> c.getElement().getTextRecursively())
                        .filter(t -> !t.isEmpty()).collect(java.util.stream.Collectors.joining(" ")))
                .toList();
    }

    // reading the values

    void clickReadNow() {
        window.findButton().withClassName("read-now").click();
    }

    boolean canReadNow() {
        return window.findButton().withClassName("read-now").component().isEnabled();
    }

    boolean readNowShowsBusy() {
        return window.findButton().withClassName("read-now").component().hasClassName("busy");
    }

    boolean showsReadingOverlay() {
        return window.findDiv().withClassName("reading").exists();
    }

    boolean valuesAreBusy() {
        return window.findDiv().withClassName("values").component().hasClassName("busy");
    }

    boolean showsReadNow() {
        return window.findButton().withClassName("read-now").exists();
    }

    boolean showsValues() {
        return window.findDiv().withClassName("values").exists();
    }

    // control

    /** The top card's button: opens the admin area, or goes back to the values. */
    void clickAdminArea() {
        window.findButton().withClassName("admin-area-toggle").click();
        window.roundTrip(); // a tab's content is attached with the response
    }

    boolean showsAdminAreaButton() {
        return window.findButton().withClassName("admin-area-toggle").exists();
    }

    String adminAreaButton() {
        return window.findButton().withClassName("admin-area-toggle").component().getText();
    }

    boolean canOpenAdminArea() {
        return window.findButton().withClassName("admin-area-toggle").component().isEnabled();
    }

    /** The Admin area button's tooltip text, or null without one. */
    String adminAreaTooltip() {
        var tooltip = window.findButton().withClassName("admin-area-toggle").component().getTooltip();
        return tooltip == null ? null : tooltip.getText();
    }

    boolean showsAdminArea() {
        return window.findTabSheet().withClassName("admin-area").exists();
    }

    java.util.List<String> tabs() {
        return window.test(adminArea()).getTabLabels();
    }

    String selectedTab() {
        return window.test(adminArea()).getSelectedTabLabel();
    }

    void selectTab(String label) {
        window.test(adminArea()).select(label);
        window.roundTrip();
    }

    private com.vaadin.flow.component.tabs.TabSheet adminArea() {
        return window.findTabSheet().withClassName("admin-area").component();
    }

    /** The note where the controller's screen would be, or "" while this tab has control. */
    String frameNote() {
        var note = window.findDiv().withClassName("idle");
        return note.exists() ? note.component().getElement().getTextRecursively() : "";
    }

    /** Every text on the page, shown or not. */
    String allText() {
        return window.getCurrentView().getElement().getTextRecursively();
    }

    // users

    /** Each row as "name, email, last login or try | role | buttons". */
    java.util.List<String> users() {
        var grid = usersGrid();
        return java.util.stream.IntStream.range(0, window.test(grid).size())
                .mapToObj(row -> Stream.of("person", "role", "actions")
                        .map(column -> window.test(grid).getCellComponent(row, column).getChildren()
                                .map(c -> c.getElement().getTextRecursively()).filter(text -> !text.isEmpty())
                                .collect(java.util.stream.Collectors.joining(", ")))
                        .collect(java.util.stream.Collectors.joining(" | ")))
                .toList();
    }

    boolean showsUsers() {
        return window.findGrid(People.Person.class).exists();
    }

    /** Whether this row's role badge carries the lock of a fixed admin. */
    boolean showsALock(int row) {
        return window.test(usersGrid()).getCellComponent(row, "role").getChildren()
                .anyMatch(com.vaadin.flow.component.icon.Icon.class::isInstance);
    }

    /** Clicks a button in this person's row. */
    void clickUserAction(String email, String action) {
        var grid = usersGrid();
        int row = java.util.stream.IntStream.range(0, window.test(grid).size())
                .filter(r -> window.test(grid).getRow(r).email().equals(email)).findFirst().orElseThrow();
        var button = window.test(grid).getCellComponent(row, "actions").getChildren()
                .map(com.vaadin.flow.component.button.Button.class::cast).filter(b -> action.equals(b.getText()))
                .findFirst().orElseThrow();
        window.test(button).click();
        window.roundTrip();
    }

    private com.vaadin.flow.component.grid.Grid<People.Person> usersGrid() {
        return window.findGrid(People.Person.class).component();
    }

    /** Whether each button in the people's rows, "Let in", Refresh and an open question's button is off once clicked. */
    boolean everyUserActionIsDisabledOnClick() {
        var grid = usersGrid();
        var buttons = new java.util.ArrayList<>(java.util.stream.IntStream.range(0, window.test(grid).size()).boxed()
                .flatMap(row -> window.test(grid).getCellComponent(row, "actions").getChildren())
                .map(com.vaadin.flow.component.button.Button.class::cast).toList());
        if (buttons.isEmpty()) {
            throw new AssertionError("no button in any row");
        }
        for (String name : java.util.List.of("let-in-button", "refresh", "confirm")) {
            buttons.add(window.findButton().withClassName(name).component()); // fails when there is none
        }
        return buttons.stream().allMatch(com.vaadin.flow.component.button.Button::isDisableOnClick);
    }

    /** Whether the server still holds this person anywhere on the page: in a grid's items or in a text, shown or not. */
    boolean holds(String email) {
        return all(window.getUI()).anyMatch(c -> c.getElement().getText().contains(email)
                || c instanceof com.vaadin.flow.component.grid.Grid<?> grid && grid.getListDataView().getItems()
                        .anyMatch(item -> item instanceof People.Person p && p.email().equals(email)));
    }

    /** Whether the keyboard focus is on the Refresh button. */
    boolean refreshHasTheFocus() {
        return window.test(window.findButton().withClassName("refresh").component()).isFocused();
    }

    /** Types an address into the "let a person in" field and presses Enter there. */
    void letsInWithEnter(String email) {
        var field = window.findEmailField().component();
        field.setValue(email);
        // window.fireShortcut presses the key outside of any field
        com.vaadin.browserless.internal.Shortcuts._fireShortcut(field, com.vaadin.flow.component.Key.ENTER);
    }

    void pressesEnterOutsideTheField() {
        window.fireShortcut(com.vaadin.flow.component.Key.ENTER);
    }

    int openQuestions() {
        return window.findDialog().withClassName("confirm-dialog").components().size();
    }

    /** How long the open notification stays, in milliseconds. */
    int notificationStays() {
        return window.findNotification().component().getDuration();
    }

    /** The question before something is taken away from a person, or "" when none is open. */
    String confirmQuestion() {
        var dialog = window.findDialog().withClassName("confirm-dialog");
        return dialog.exists() ? window.find(com.vaadin.flow.component.html.Paragraph.class, dialog.component()).all()
                .stream().map(p -> p.getText()).collect(java.util.stream.Collectors.joining(" ")) : "";
    }

    /** Types an address into the "let a person in" field and clicks its button. */
    void letsIn(String email) {
        window.findEmailField().component().setValue(email);
        window.findButton().withClassName("let-in-button").click();
    }

    /** What the "let a person in" field shows, and its error, or "" without one. */
    String letInField() {
        return window.findEmailField().component().getValue();
    }

    String letInError() {
        var field = window.findEmailField().component();
        return field.isInvalid() ? field.getErrorMessage() : "";
    }

    /** The same person's page, built by the test, in place of the one the router opened. */
    void replaceWith(java.util.function.Supplier<ScreenView> page) {
        window.activate();
        ((ScreenView) window.getCurrentView()).removeFromParent();
        window.getUI().add(page.get());
        window.roundTrip();
    }

    /** Runs a task on a thread without a request, as the scheduler does, and delivers what it changed. */
    void afterTheTimerRan(Runnable task) throws InterruptedException {
        Thread.ofPlatform().start(task).join();
        window.roundTrip();
    }

    /** What the page's own check does every minute, at this time. */
    void minutePassesAt(Instant now) {
        var view = (ScreenView) window.getCurrentView();
        window.getUI().accessSynchronously(() -> view.closeEndedArea(now));
        window.roundTrip();
    }

    void confirms() {
        window.findButton().withClassName("confirm").click();
        window.roundTrip();
    }

    void cancels() {
        window.findButton().withText("Cancel").click();
    }

    void clickRefreshUsers() {
        window.findButton().withClassName("refresh").click();
        window.roundTrip();
    }

    /** Why there is no list of people, or "" while there is one; its element is always there for screen readers. */
    String usersProblem() {
        var problem = window.findSpan().withClassName("problem").component();
        if (!"status".equals(problem.getElement().getAttribute("role"))) {
            throw new AssertionError("screen readers would not announce it");
        }
        return problem.getText();
    }

    java.util.List<String> notifications() {
        return window.findNotification().components().stream().map(n -> new NotificationLocator(n).getText()).toList();
    }

    void clickToggle() {
        window.findButton().withClassName("toggle").click();
    }

    /** A click from a page that has not yet received the server's update (a lost race). */
    void clickToggleOnAStalePage() {
        var toggle = window.findButton().withClassName("toggle").component();
        com.vaadin.flow.component.ComponentUtil.fireEvent(toggle,
                new com.vaadin.flow.component.ClickEvent<>(toggle));
    }

    boolean showsToggle() {
        return window.findButton().withClassName("toggle").exists();
    }

    boolean showsLanNote() {
        return window.findSpan().withClassName("lan-note").exists();
    }

    /** Where the page sent the browser with {@code Page.setLocation}, or null. */
    String requestedLocation() {
        return window.getExternalNavigationURL();
    }

    /** The toggle's tooltip text, or null without one. */
    String toggleTooltip() {
        var tooltip = window.findButton().withClassName("toggle").component().getTooltip();
        return tooltip == null ? null : tooltip.getText();
    }

    /** The hover text of the line that says how often the menus are read (countdown, stale rule, retry). */
    String everyTooltip() {
        return window.findSpan().withClassName("every").component().getTitle().orElse("");
    }

    /** Read now's tooltip text, or null without one. */
    String readNowTooltip() {
        var tooltip = window.findButton().withClassName("read-now").component().getTooltip();
        return tooltip == null ? null : tooltip.getText();
    }

    /** Opens the page the way Cloudflare's admin app does after refusing the login (its deny URL). */
    void openAfterRefusedAdminLogin() {
        window.getUI().navigate("", com.vaadin.flow.router.QueryParameters.of("admin", "denied"));
        refresh();
    }

    /**
     * Opens the page the way Cloudflare's admin app does after the admin login that Admin area started {@code ago}:
     * the wish "Log in as admin" left in the browser's session, then the page again.
     */
    void openAfterAdminLogin(Duration ago) {
        openAfterAdminLogin(ScreenView.Wish.ADMIN, ago);
    }

    /** The same after the admin login that Read now ({@code READ}) or Admin area ({@code ADMIN}) started. */
    void openAfterAdminLogin(ScreenView.Wish wish, Duration ago) {
        window.getUI().getSession().setAttribute(ScreenView.AFTER_LOGIN,
                new ScreenView.AfterLogin(wish, Instant.now().minus(ago)));
        window.getUI().navigate("");
        refresh();
        window.roundTrip();
    }

    /** True while the browser's session still remembers that Admin area sent it to the admin login. */
    boolean remembersTheWishForTheAdminArea() {
        return remembersTheWish(ScreenView.Wish.ADMIN);
    }

    /** True while the browser's session still remembers that this button sent it to the admin login. */
    boolean remembersTheWish(ScreenView.Wish wish) {
        return window.getUI().getSession().getAttribute(ScreenView.AFTER_LOGIN) instanceof ScreenView.AfterLogin a
                && a.wish() == wish;
    }

    /** The "not an admin yet" note's text, or "" when it isn't open. */
    String adminDeniedNote() {
        return window.findDialog().withClassName("denied-dialog").exists()
                ? window.findParagraph().component().getText() : "";
    }

    void closeAdminDeniedNote() {
        window.findButton().withText("OK").click();
    }

    String toggleText() {
        return window.findButton().withClassName("toggle").component().getText();
    }

    boolean canToggle() {
        return window.findButton().withClassName("toggle").component().isEnabled();
    }

    String lockInfo() {
        return window.findSpan().withClassName("lock-info").component().getText();
    }

    boolean showsLockInfo() {
        return window.findSpan().withClassName("lock-info").exists();
    }

    boolean showsDangerBanner() {
        return window.findDiv().withClassName("danger").exists();
    }

    boolean showsNativeScreen() {
        return window.findImage().withClassName("screen").exists();
    }

    /** What the server sent this page as the live screen, also while it is hidden (an empty image costs no push). */
    String nativeScreenSource() {
        return all(window.getUI()).filter(c -> c instanceof Image && c.getElement().getClassList().contains("screen"))
                .findFirst().orElseThrow().getElement().getProperty("src", "");
    }

    private static Stream<Component> all(Component c) {
        return Stream.concat(Stream.of(c), c.getChildren().flatMap(HeatingPage::all));
    }

    /**
     * Skips the browser's click on the image, which browserless cannot deliver with its position: calls the handler
     * the click listener calls. That the image is present at all for the holder is checked with {@link #showsNativeScreen()}.
     */
    void tapScreen(int x, int y) {
        ((ScreenView) window.getCurrentView()).tap(x, y);
    }

    String notification() {
        return window.findNotification().getText();
    }

    boolean showsNotification() {
        return window.findNotification().exists();
    }

    /** The texts of the open warnings, such as the one for a stopped reading. */
    java.util.List<String> warnings() {
        return window.findNotification().withTheme(NotificationVariant.WARNING).components().stream()
                .map(n -> new NotificationLocator(n).getText()).toList();
    }

    // language and theme

    void switchLanguage() {
        window.findButton().withCondition(b -> "DE".equals(b.getText()) || "EN".equals(b.getText())).click();
        window.roundTrip();
    }

    /** The browser's stored language arrives, as it does shortly after the page opened. */
    void browserSpeaks(Locale language) {
        window.getUI().setLocale(language);
        window.roundTrip();
    }

    String languageButton() {
        return window.findButton().withCondition(b -> "DE".equals(b.getText()) || "EN".equals(b.getText()))
                .component().getText();
    }

    void clickTheme() {
        themeButton().click();
    }

    /** The icon names the scheme a click switches to: the moon while light, the sun while dark. */
    String themeIcon() {
        return ((SvgIcon) themeButton().component().getIcon()).getSrc();
    }

    private com.vaadin.flow.component.button.ButtonLocator themeButton() {
        return window.findButton().withCondition(b -> b.getIcon() instanceof SvgIcon);
    }

    // install hint

    /** What the browser tells the page on load: its platform. */
    void browserIs(String platform) {
        ((ScreenView) window.getCurrentView()).installHint(platform);
    }

    /** The log-out icon's name for screen readers, or null without one. */
    String logoutLabel() {
        return all((Component) window.getCurrentView())
                .filter(c -> c instanceof Button b && b.hasClassName("logout"))
                .map(c -> ((Button) c).getAriaLabel().orElseThrow())
                .findFirst().orElse(null);
    }

    void clickLogOut() {
        window.findButton().withClassName("logout").click();
    }

    /** Records the scripts the server sends the browser from here on. */
    ExecutedJavaScript capturesScripts() {
        return ExecutedJavaScript.capture(window.getUI());
    }

    WrappedSession httpSession() {
        return window.getUI().getSession().getSession();
    }

    boolean hasInstallButton() {
        return window.findButton().withClassName("install").exists(); // finds visible buttons only
    }

    void clickInstall() {
        window.findButton().withClassName("install").click();
    }

    /** The hint's text, or "" when it isn't open. */
    String installHint() {
        return window.findDialog().withClassName("install-dialog").exists()
                ? window.findParagraph().component().getText() : "";
    }

    void closeInstallHint() {
        window.findButton().withText("OK").click();
    }

    // log

    void openLog() {
        window.findButton().withAriaLabel("Show log").click();
    }

    int openLogs() {
        return window.findDialog().components().size();
    }

    boolean showsLog() {
        return window.findDialog().exists();
    }

    String logText() {
        return window.findDiv().withClassName("log-text").component().getText();
    }

    // dashboard

    static final String MENU_MARK = "read from the menus, not live";

    private static boolean menuMarked(Component value) {
        return value.getChildren().anyMatch(c -> c.getElement().getClassList().contains("menu-mark"));
    }

    /**
     * The keys marked with an asterisk because their value was read from the menus (a label, a gauge caption, a chip,
     * a timeline; a tank layer, which has no key, carries it itself), checking the explanation for screen readers.
     */
    java.util.List<String> menuLabels() {
        return window.findSpan().withClassName("menu-mark").components().stream().map(mark -> {
            if (!MENU_MARK.equals(mark.getElement().getAttribute("aria-label"))
                    || !MENU_MARK.equals(mark.getElement().getAttribute("title"))) {
                throw new AssertionError("an asterisk without its explanation");
            }
            return mark.getParent().orElseThrow().getElement().getText();
        }).toList();
    }

    boolean showsMenuNote() {
        var note = window.findSpan().withClassName("menu-note");
        return note.exists() && note.component().isVisible();
    }

    /** The tooltip of the read time of the card with this theme class, as screen readers hear it. */
    String cardTimeTip(String theme) {
        return window.findDiv().withClassName(theme).components().stream()
                .flatMap(card -> card.getChildren())
                .filter(c -> c.getElement().getClassList().contains("card-time"))
                .map(c -> c.getElement().getAttribute("aria-label")).findFirst().orElse("");
    }

    /** The read time at the top right of the card with this theme class (heating, hot-water, boiler ...), or "". */
    String cardTime(String theme) {
        return window.findDiv().withClassName(theme).components().stream()
                .flatMap(card -> card.getChildren())
                .filter(c -> c.getElement().getClassList().contains("card-time"))
                .map(c -> c.getElement().getText()).findFirst().orElse("");
    }

    /** The fault badges in the title row of the card with this theme class, such as "No fault" or "Fault E12". */
    java.util.List<String> faultBadges(String theme) {
        return faultBadges(window, theme).map(badge -> badge.getChildren().map(c -> c.getElement().getTextRecursively())
                .filter(t -> !t.isEmpty()).collect(java.util.stream.Collectors.joining(" "))).toList();
    }

    /** Whether the card with this theme class shows a fault badge as a warning. */
    boolean warnsOfAFault(String theme) {
        return faultBadges(window, theme).anyMatch(badge -> badge.getElement().getClassList().contains("warning"));
    }

    /** How often a text shows anywhere in the card with this theme class, title row included. */
    long timesInCard(String theme, String text) {
        return window.findDiv().withClassName(theme).components().stream()
                .flatMap(HeatingPage::withDescendants)
                .filter(c -> c.getChildren().findAny().isEmpty() && text.equals(c.getElement().getText())).count();
    }

    private static Stream<Component> withDescendants(Component c) {
        return Stream.concat(Stream.of(c), c.getChildren().flatMap(HeatingPage::withDescendants));
    }

    private static Stream<Component> faultBadges(BrowserlessUIContext window, String theme) {
        return window.findDiv().withClassName(theme).components().stream().flatMap(Component::getChildren)
                .filter(c -> c.getElement().getClassList().contains("card-head")).flatMap(Component::getChildren)
                .filter(c -> c.getElement().getClassList().contains("fault-badge"));
    }

    /** Whether the card with this theme class is marked read in the running reading: its arrow no longer spins. */
    boolean cardIsRead(String theme) {
        return window.findDiv().withClassName(theme).components().stream()
                .anyMatch(c -> c.getElement().getClassList().contains("read"));
    }

    boolean showsCard(String title) {
        return window.findSpan().withText(title).exists();
    }

    /** Each gauge as "value min..max", from its scale labels, checked against what it tells screen readers. */
    java.util.List<String> gauges() {
        return window.findDiv().withClassName("gauge").components().stream().map(gauge -> {
            var texts = gauge.getChildren().map(c -> c.getElement().getText()).toList();
            var e = gauge.getElement();
            // a value from the menus carries an asterisk, and screen readers hear why
            var parts = gauge.getChildren().toList();
            // a value from the menus: the asterisk is on the caption, and screen readers hear why
            boolean marked = menuMarked(parts.get(3));
            String spoken = e.getAttribute("aria-valuetext");
            if (!"meter".equals(e.getAttribute("role")) || spoken == null || !spoken.startsWith(texts.get(0))
                    || marked != spoken.contains(MENU_MARK) || menuMarked(parts.get(0))) {
                throw new AssertionError("the gauge for " + texts.get(0) + " tells screen readers something else");
            }
            return texts.get(0) + " " + texts.get(1) + ".." + texts.get(2) + (marked ? " *" : "");
        }).toList();
    }

    /** The weather source's link text, or "" without it; checks where it leads. */
    String weatherSource() {
        var link = window.findAnchor().withClassName("attribution");
        if (!link.exists()) {
            return "";
        }
        var a = link.component();
        if (!"https://open-meteo.com/".equals(a.getHref()) || !"noopener".equals(a.getElement().getAttribute("rel"))) {
            throw new AssertionError("the weather source links to " + a.getHref());
        }
        return a.getText();
    }

    /** What the heating picture shows for this value key (its text's {@code data-key}), or null without it. */
    String schematic(String key) {
        return schematicPart("[data-key=\"" + key + "\"]").map(org.jsoup.nodes.Element::text).orElse(null);
    }

    /** Whether the heating picture has a part matching this CSS selector, such as {@code .flame.off}. */
    boolean schematicHas(String selector) {
        return schematicPart(selector).isPresent();
    }

    private java.util.Optional<org.jsoup.nodes.Element> schematicPart(String selector) {
        var schematic = window.findDiv().withClassName("schematic");
        if (!schematic.exists()) {
            return java.util.Optional.empty();
        }
        var picture = (com.vaadin.flow.component.Html) schematic.component().getChildren().findFirst().orElseThrow();
        return java.util.Optional.ofNullable(org.jsoup.Jsoup.parse(picture.getInnerHtml()).selectFirst(selector));
    }

    boolean showsEnglishLabelsNotice() {
        return window.findDiv().withClassName("notice").exists();
    }
}

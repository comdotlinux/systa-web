package io.github.comdotlinux.stouch.ui;

import com.vaadin.browserless.BrowserlessUIContext;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.icon.SvgIcon;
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

    // header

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

    boolean showsText(String text) {
        return window.findSpan().withTextContaining(text).exists();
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

    void clickToggle() {
        window.findButton().withClassName("toggle").click();
    }

    boolean showsToggle() {
        return window.findButton().withClassName("toggle").exists();
    }

    boolean showsLanNote() {
        return window.findSpan().withClassName("lan-note").exists();
    }

    /** Where the page sent the browser with {@code Page.setLocation}, or null; reads (and drops) the pending JS. */
    String requestedLocation() {
        return window.getUI().getInternals().dumpPendingJavaScriptInvocations().stream()
                .map(pending -> pending.getInvocation())
                .filter(js -> js.getExpression().contains("window.open"))
                .map(js -> String.valueOf(js.getParameters().getFirst()))
                .findFirst().orElse(null);
    }

    /** The toggle's tooltip text, or null without one. */
    String toggleTooltip() {
        var tooltip = window.findButton().withClassName("toggle").component().getTooltip();
        return tooltip == null ? null : tooltip.getText();
    }

    /** Opens the page the way Cloudflare's admin app does after refusing the login (its deny URL). */
    void openAfterRefusedAdminLogin() {
        window.getUI().navigate("", com.vaadin.flow.router.QueryParameters.of("admin", "denied"));
        refresh();
    }

    /** The "not an admin yet" note's text, or "" when it isn't open. */
    String adminDeniedNote() {
        return window.findDialog().withClassName("denied-dialog").exists()
                ? window.findParagraph().component().getText() : "";
    }

    void closeAdminDeniedNote() {
        window.findButton().withText("OK").click();
    }

    /** The admin login hint's text, or "" when it isn't open. */
    String elevateHint() {
        return window.findDialog().withClassName("elevate-dialog").exists()
                ? window.findParagraph().component().getText() : "";
    }

    void cancelElevate() {
        window.findButton().withText("Cancel").click();
    }

    void continueToAdminLogin() {
        window.findButton().withText("Log in as admin").click();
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

    // language and theme

    void switchLanguage() {
        window.findButton().withCondition(b -> "DE".equals(b.getText()) || "EN".equals(b.getText())).click();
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

    /** What the browser tells the page on load: its platform and whether this browser saw the hint before. */
    void browserIs(String platform, boolean hintShownBefore) {
        ((ScreenView) window.getCurrentView()).installHint(platform, hintShownBefore);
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

    boolean showsCard(String title) {
        return window.findSpan().withText(title).exists();
    }

    /** Each gauge as "value min..max", from its scale labels, checked against what it tells screen readers. */
    java.util.List<String> gauges() {
        return window.findDiv().withClassName("gauge").components().stream().map(gauge -> {
            var texts = gauge.getChildren().map(c -> c.getElement().getText()).toList();
            var e = gauge.getElement();
            if (!"meter".equals(e.getAttribute("role")) || !texts.get(0).equals(e.getAttribute("aria-valuetext"))) {
                throw new AssertionError("the gauge for " + texts.get(0) + " tells screen readers something else");
            }
            return texts.get(0) + " " + texts.get(1) + ".." + texts.get(2);
        }).toList();
    }

    boolean showsEnglishLabelsNotice() {
        return window.findDiv().withClassName("notice").exists();
    }
}

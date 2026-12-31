package io.github.comdotlinux.stouch.ui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import io.github.comdotlinux.stouch.ui.ScreenView.Wish;
import java.time.Duration;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/** Only elevated admins operate; Cloudflare viewers are sent to the admin login, the home LAN only views. */
class WhoMayOperateTest extends BrowserlessStoryTest {

    @Test
    void an_admin_sees_admin_area_and_read_now() {
        var alice = resident();

        assertThat(alice.page.showsAdminAreaButton()).isTrue();
        assertThat(alice.page.showsReadNow()).isTrue();
        assertThat(alice.page.showsLanNote()).isFalse();
        assertThat(alice.page.adminAreaTooltip()).isNull();
    }

    @Test
    void an_admin_reads_now_without_going_to_the_admin_login() {
        var alice = resident();
        alice.page.requestedLocation(); // drop what the page ran on opening

        alice.readsNow();

        verify(session).readNow();
        assertThat(alice.page.requestedLocation()).isNull();
    }

    @Test
    void a_cloudflare_viewer_is_sent_to_the_admin_login_by_admin_area() {
        var bob = viewer();

        assertThat(bob.page.showsAdminAreaButton()).isTrue();
        assertThat(bob.page.showsReadNow()).isTrue();
        assertThat(bob.page.showsLanNote()).isFalse();
        bob.page.requestedLocation(); // drop what the page ran on opening

        assertThat(bob.page.adminAreaTooltip()).startsWith("The admin area is only for admins");

        bob.opensTheAdminArea();

        assertThat(bob.page.requestedLocation()).isEqualTo("/admin"); // no dialog: the admin page says what it is for
        assertThat(bob.page.remembersTheWishForTheAdminArea()).isTrue();
        assertThat(bob.page.showsAdminArea()).isFalse();
        assertThat(lock.holder().peek()).isNull();
    }

    @Test
    void a_cloudflare_viewer_is_sent_to_the_admin_login_by_read_now() {
        var bob = viewer();
        bob.page.requestedLocation(); // drop what the page ran on opening
        assertThat(bob.page.canReadNow()).isTrue();

        bob.readsNow();

        assertThat(bob.page.requestedLocation()).isEqualTo("/admin");
        assertThat(bob.page.remembersTheWish(Wish.READ)).isTrue();
        verify(session, never()).readNow();
    }

    @Test
    void an_admin_back_from_the_admin_login_that_read_now_started_has_the_reading_started_once() {
        var alice = resident();

        alice.page.openAfterAdminLogin(Wish.READ, Duration.ofSeconds(40));

        verify(session).readNow();
        assertThat(alice.page.remembersTheWish(Wish.READ)).isFalse();
        assertThat(lock.holder().peek()).isNull(); // reading, not control
    }

    @Test
    void a_wish_for_a_reading_older_than_five_minutes_is_dropped() {
        var alice = resident();

        alice.page.openAfterAdminLogin(Wish.READ, Duration.ofMinutes(6));

        verify(session, never()).readNow();
        assertThat(alice.page.remembersTheWish(Wish.READ)).isFalse();
    }

    @Test
    void after_a_refused_admin_login_read_now_and_admin_area_are_for_admins_only() {
        var bob = viewer();

        bob.page.openAfterRefusedAdminLogin();
        bob.page.closeAdminDeniedNote();

        assertThat(bob.page.showsReadNow()).isTrue();
        assertThat(bob.page.showsAdminAreaButton()).isTrue();
        assertThat(bob.page.canReadNow()).isFalse();
        assertThat(bob.page.canOpenAdminArea()).isFalse();
        assertThat(bob.page.readNowTooltip()).isEqualTo("Admins only");
        assertThat(bob.page.adminAreaTooltip()).isEqualTo("Admins only");

        bob.switchesLanguage(); // rebuilt: still disabled for the rest of the session

        assertThat(bob.page.canReadNow()).isFalse();
        assertThat(bob.page.canOpenAdminArea()).isFalse();
        assertThat(bob.page.adminAreaTooltip()).isEqualTo("Nur für Admins");
    }

    @Test
    void a_refused_admin_login_lands_back_on_the_values_with_a_note() {
        var bob = viewer();
        assertThat(bob.page.adminDeniedNote()).isEmpty();

        bob.page.openAfterRefusedAdminLogin();

        assertThat(bob.page.adminDeniedNote()).contains("Ask the admin to promote you");
        assertThat(bob.page.showsValues()).isTrue();
        bob.page.switchLanguage(); // still open, now in German
        assertThat(bob.page.adminDeniedNote()).contains("Bitte den Admin, dich freizuschalten");
        bob.page.closeAdminDeniedNote();
        assertThat(bob.page.adminDeniedNote()).isEmpty();
    }

    @Test
    void an_admin_back_from_the_admin_login_that_admin_area_started_has_it_open_but_not_control() {
        var alice = resident(); // as Cloudflare sends her back: elevated now

        alice.page.openAfterAdminLogin(Duration.ofSeconds(40));

        assertThat(alice.page.showsAdminArea()).isTrue();
        assertThat(alice.page.selectedTab()).isEqualTo("Controller");
        assertThat(alice.page.showsNativeScreen()).isFalse();
        assertThat(lock.holder().peek()).isNull(); // control is a click of its own
        assertThat(alice.page.remembersTheWishForTheAdminArea()).isFalse(); // a reload later doesn't open it again
    }

    @Test
    void a_wish_for_the_admin_area_older_than_five_minutes_is_dropped() {
        var alice = resident();

        alice.page.openAfterAdminLogin(Duration.ofMinutes(6));

        assertThat(alice.page.showsAdminArea()).isFalse();
        assertThat(lock.holder().peek()).isNull();
        assertThat(alice.page.remembersTheWishForTheAdminArea()).isFalse();
    }

    @Test
    void a_viewer_whose_admin_login_was_refused_does_not_get_the_admin_area_and_the_wish_is_gone() {
        var bob = viewer();
        bob.opensTheAdminArea();
        assertThat(bob.page.remembersTheWishForTheAdminArea()).isTrue();

        bob.page.openAfterRefusedAdminLogin();

        assertThat(lock.holder().peek()).isNull();
        assertThat(bob.page.showsAdminArea()).isFalse();
        assertThat(bob.page.remembersTheWishForTheAdminArea()).isFalse();
    }

    @Test
    void a_lan_viewer_sees_admin_area_and_read_now_disabled_with_the_note() {
        var carol = lanViewer();
        String why = "Operating the heating needs the login over the internet.";

        assertThat(carol.page.showsAdminAreaButton()).isTrue();
        assertThat(carol.page.showsReadNow()).isTrue();
        assertThat(carol.page.canOpenAdminArea()).isFalse();
        assertThat(carol.page.canReadNow()).isFalse();
        assertThat(carol.page.adminAreaTooltip()).isEqualTo(why);
        assertThat(carol.page.readNowTooltip()).isEqualTo(why);
        assertThat(carol.page.showsLanNote()).isTrue();
        assertThat(carol.page.showsText("Operating the heating needs the login over the internet.")).isTrue();
    }

    @Test
    void the_lan_note_is_german_by_default() {
        var carol = person(Locale.GERMAN, "lan", "USER");

        assertThat(carol.page.showsText("Bedienen geht nur mit Anmeldung über das Internet.")).isTrue();
    }

    @Test
    void a_viewer_tap_never_reaches_the_controller_with_the_lock() {
        var bob = viewer();
        bob.opensTheAdminArea();

        assertThat(bob.page.showsNativeScreen()).isFalse();
        assertThat(lock.holder().peek()).isNull();
        verify(session, never()).tap(anyString(), anyInt(), anyInt());
    }

    @Test
    void a_viewer_still_sees_the_values_while_an_admin_operates() {
        var alice = resident();
        var bob = viewer();
        alice.takesControl();
        bob.looksAgainUntil(() -> bob.page.barHasClass("other"));

        assertThat(alice.page.showsNativeScreen()).isTrue();
        assertThat(bob.page.showsNativeScreen()).isFalse();
        assertThat(bob.page.showsValues()).isTrue();
        assertThat(bob.page.showsToggle()).isFalse();
    }
}

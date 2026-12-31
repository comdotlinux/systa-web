// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.comdotlinux.stouch.ui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atMostOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.vaadin.flow.shared.Registration;
import com.vaadin.flow.spring.security.AuthenticationContext;
import io.github.comdotlinux.People;
import io.github.comdotlinux.People.Listing;
import io.github.comdotlinux.People.Outcome;
import io.github.comdotlinux.People.Person;
import io.github.comdotlinux.People.Role;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.ScheduledFuture;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.TaskScheduler;

/** The admin area: control beside the controller's screen, and the people of the house. */
class AdminAreaTest extends BrowserlessStoryTest {

    private static final String RAN_OUT =
            "The admin login ran out, or this account is no longer admin. Open the admin area again to log in.";
    private static final Instant TIME = Instant.parse("2026-12-08T09:00:00Z");
    private static final Person ANNA = new Person("anna@example.com", "Anna", Role.ADMIN, true, TIME, null, List.of());
    private static final Person ALICE = new Person("Alice@Example.com", "Alice", Role.ADMIN, false, TIME, null, List.of());
    private static final Person CARL = new Person("carl@example.com", null, Role.ADMIN, false, null, null, List.of());
    private static final Person BOB = new Person("bob@example.com", "Bob", Role.VIEWER, false, TIME, null, List.of());
    private static final Person DAVE = new Person("dave@example.com", null, Role.PENDING, false, null, TIME,
            List.of("google"));

    @Autowired
    private AuthenticationContext auth;

    private void livesHere(Person... persons) {
        when(people.list()).thenReturn(new Listing(Outcome.OK, List.of(persons), false));
    }

    /** An admin (alice) with the Users tab open. */
    private Resident inUsers() {
        var alice = resident();
        alice.opensTheAdminArea();
        alice.page.selectTab("Users");
        return alice;
    }

    // the area

    @Test
    void the_top_card_has_admin_area_and_no_take_control() {
        var alice = resident();

        assertThat(alice.page.adminAreaButton()).isEqualTo("Admin area");
        assertThat(alice.page.showsToggle()).isFalse();
        assertThat(alice.page.showsValues()).isTrue();
        assertThat(resident(Locale.GERMAN).page.adminAreaButton()).isEqualTo("Admin-Bereich");
    }

    @Test
    void opening_the_area_shows_the_controller_tab_and_never_takes_control() {
        var alice = resident();

        alice.opensTheAdminArea();

        assertThat(alice.page.tabs()).containsExactly("Controller", "Users");
        assertThat(alice.page.selectedTab()).isEqualTo("Controller");
        assertThat(alice.page.showsValues()).isFalse();
        assertThat(alice.page.adminAreaButton()).isEqualTo("Back to the values");
        assertThat(alice.page.frameNote()).isEqualTo("Nobody has control. Take control below to operate the heating.");
        assertThat(lock.holder().peek()).isNull();
        verify(people, never()).list(); // not before the Users tab
    }

    @Test
    void the_area_without_take_control_never_touches_the_controller_and_the_page_stays_a_viewer() {
        var viewer = mock(Registration.class);
        when(session.addViewer()).thenReturn(viewer);
        var alice = resident();

        alice.opensTheAdminArea();
        alice.page.selectTab("Users");
        alice.page.selectTab("Controller");
        alice.closesTheAdminArea();
        alice.opensTheAdminArea();

        verify(session, never()).tap(anyString(), anyInt(), anyInt());
        verify(session, never()).readNow();
        assertThat(lock.holder().peek()).isNull();
        verify(session, times(1)).addViewer();
        verify(viewer, never()).remove();
    }

    @Test
    void take_control_in_the_controller_tab_shows_the_live_screen_and_release_brings_the_note_back() {
        var alice = resident();
        alice.opensTheAdminArea();

        alice.takesControl();
        assertThat(lock.holder().peek()).isNotNull();
        assertThat(alice.page.showsNativeScreen()).isTrue();
        assertThat(alice.page.showsDangerBanner()).isTrue();
        assertThat(alice.page.frameNote()).isEmpty();
        assertThat(alice.page.toggleText()).isEqualTo("Release control");

        alice.releasesControl();
        assertThat(lock.holder().peek()).isNull();
        assertThat(alice.page.showsNativeScreen()).isFalse();
        assertThat(alice.page.showsDangerBanner()).isFalse();
        assertThat(alice.page.frameNote()).startsWith("Nobody has control.");
    }

    @Test
    void closing_the_area_frees_this_tabs_lock_and_shows_the_values() {
        var alice = resident();
        alice.takesControl();

        alice.closesTheAdminArea();

        assertThat(lock.holder().peek()).isNull();
        assertThat(alice.page.showsAdminArea()).isFalse();
        assertThat(alice.page.showsValues()).isTrue();
        assertThat(alice.page.adminAreaButton()).isEqualTo("Admin area");
    }

    @Test
    void closing_the_area_leaves_someone_elses_control_alone() {
        var alice = resident();
        var bob = resident();
        alice.takesControl();
        String holder = lock.holder().peek();

        bob.opensTheAdminArea();
        bob.closesTheAdminArea();

        assertThat(lock.holder().peek()).isEqualTo(holder);
    }

    @Test
    void the_area_works_while_someone_else_has_control_except_take_control() {
        livesHere(BOB);
        resident().takesControl();
        var bob = person(Locale.ENGLISH, "carl@example.com", "USER", "ADMIN");
        bob.looksAgainUntil(() -> bob.page.barHasClass("other"));

        assertThat(bob.page.canOpenAdminArea()).isTrue();
        bob.opensTheAdminArea();
        assertThat(bob.page.canToggle()).isFalse();
        assertThat(bob.page.frameNote()).isEqualTo("Someone else has control.");

        bob.page.selectTab("Users");
        assertThat(bob.page.users()).hasSize(1);
    }

    @Test
    void the_open_area_and_a_held_lock_survive_a_language_switch() {
        var alice = resident();
        alice.takesControl();
        String holder = lock.holder().peek();

        alice.switchesLanguage();

        assertThat(alice.page.showsAdminArea()).isTrue();
        assertThat(alice.page.showsValues()).isFalse();
        assertThat(alice.page.selectedTab()).isEqualTo("Steuerung");
        assertThat(lock.holder().peek()).isEqualTo(holder);
        assertThat(alice.page.showsNativeScreen()).isTrue();
        assertThat(alice.page.toggleText()).isEqualTo("Steuerung abgeben");
    }

    @Test
    void the_users_tab_and_its_list_survive_a_language_switch_without_asking_again() {
        livesHere(BOB);
        var bob = resident();
        var alice = inUsers();
        bob.takesControl();
        String holder = lock.holder().peek();

        alice.switchesLanguage();
        assertThat(alice.page.selectedTab()).isEqualTo("Benutzer");
        assertThat(alice.page.users()).singleElement().asString().contains("Nur ansehen", "Zum Admin machen, Entfernen");

        alice.page.selectTab("Steuerung");
        alice.switchesLanguage(); // the list waits while the other tab is open
        alice.page.selectTab("Users");
        assertThat(alice.page.users()).singleElement().asString().contains("Make admin, Remove");
        assertThat(lock.holder().peek()).isEqualTo(holder);
        verify(people, times(1)).list();
    }

    @Test
    void a_language_switch_closes_an_open_question() {
        livesHere(BOB);
        var alice = inUsers();
        alice.page.clickUserAction("bob@example.com", "Remove");

        alice.page.browserSpeaks(Locale.GERMAN); // the stored language arrives while the question is open

        assertThat(alice.page.confirmQuestion()).isEmpty();
        assertThat(alice.page.selectedTab()).isEqualTo("Benutzer");
        verify(people, never()).remove(anyString());
    }

    @Test
    void selecting_users_frees_this_tabs_lock() {
        var alice = resident();
        alice.takesControl();

        alice.page.selectTab("Users");
        assertThat(lock.holder().peek()).isNull();

        alice.page.selectTab("Controller");
        assertThat(alice.page.toggleText()).isEqualTo("Take control"); // not taken again by itself
    }

    @Test
    void the_area_closes_when_the_admin_login_ends_and_drops_the_people() {
        livesHere(BOB);
        var ends = Instant.now().plus(Duration.ofMinutes(3));
        when(people.adminUntil()).thenReturn(Optional.of(ends));
        var alice = inUsers();
        alice.page.clickUserAction("bob@example.com", "Remove");

        alice.page.minutePassesAt(ends.minusSeconds(1));
        assertThat(alice.page.showsAdminArea()).isTrue();
        assertThat(alice.page.holds("bob@example.com")).isTrue();

        clearInvocations(people);
        alice.page.minutePassesAt(ends.plusSeconds(1));
        assertThat(alice.page.showsAdminArea()).isFalse();
        assertThat(alice.page.showsValues()).isTrue();
        assertThat(alice.page.confirmQuestion()).isEmpty();
        assertThat(alice.page.showsUsers()).isFalse();
        assertThat(alice.page.holds("bob@example.com")).isFalse();
        assertThat(alice.page.notification()).isEqualTo(RAN_OUT);
        assertThat(alice.page.notificationStays()).isGreaterThanOrEqualTo(8000);
        verifyNoInteractions(people);
    }

    @Test
    void an_admin_who_logged_in_again_elsewhere_opens_the_area_again_without_the_admin_login() {
        var ends = Instant.now().minusSeconds(1);
        when(people.adminUntil()).thenReturn(Optional.of(ends));
        var alice = resident();
        alice.page.requestedLocation(); // drop what the page ran on opening
        alice.opensTheAdminArea();
        alice.page.minutePassesAt(Instant.now());
        assertThat(alice.page.showsAdminArea()).isFalse();

        var renewed = Instant.now().plus(Duration.ofMinutes(10));
        when(people.adminUntil()).thenReturn(Optional.of(renewed));
        alice.opensTheAdminArea();

        assertThat(alice.page.showsAdminArea()).isTrue();
        assertThat(alice.page.requestedLocation()).isNotEqualTo("/admin");
        alice.page.minutePassesAt(renewed.minusSeconds(1)); // the new end counts
        assertThat(alice.page.showsAdminArea()).isTrue();
    }

    @Test
    void an_admin_whose_login_ended_during_a_call_is_not_remembered_as_refused() {
        livesHere(BOB);
        var alice = inUsers();
        alice.page.requestedLocation(); // drop what the page ran on opening
        when(people.list()).thenReturn(new Listing(Outcome.NOT_ADMIN, List.of(), false));
        when(people.adminUntil()).thenReturn(Optional.empty());
        alice.page.clickRefreshUsers();
        assertThat(alice.page.showsAdminArea()).isFalse();

        when(people.adminUntil()).thenReturn(Optional.of(Instant.now().plus(Duration.ofMinutes(15)))); // again admin
        alice.opensTheAdminArea();

        assertThat(alice.page.showsAdminArea()).isTrue();
        assertThat(alice.page.requestedLocation()).isNotEqualTo("/admin");
    }

    @Test
    void back_with_the_wish_but_no_longer_admin_the_page_says_so_and_opens_nothing() {
        var login = new AdminLogin("alice@example.com");
        var alice = resident(login);
        login.runsOut();

        alice.page.openAfterAdminLogin(Duration.ofSeconds(40));

        assertThat(alice.page.showsAdminArea()).isFalse();
        assertThat(alice.page.showsValues()).isTrue();
        assertThat(alice.page.notification()).isEqualTo(RAN_OUT);
        assertThat(alice.page.remembersTheWishForTheAdminArea()).isFalse();
        verifyNoInteractions(people);
    }

    @Test
    void the_page_itself_starts_the_check_that_closes_the_area_every_minute() throws Exception {
        var timer = mock(TaskScheduler.class);
        doReturn(mock(ScheduledFuture.class)).when(timer).scheduleAtFixedRate(any(), any(Duration.class));
        var alice = resident();
        alice.page.replaceWith(() -> new ScreenView(session, lock, openMeteo, auth, names, people, timer));
        when(people.adminUntil()).thenReturn(Optional.of(Instant.now())); // ends as the area opens
        alice.opensTheAdminArea();
        assertThat(alice.page.showsAdminArea()).isTrue();

        var check = ArgumentCaptor.forClass(Runnable.class);
        verify(timer).scheduleAtFixedRate(check.capture(), eq(Duration.ofMinutes(1)));
        alice.page.afterTheTimerRan(check.getValue());

        assertThat(alice.page.showsAdminArea()).isFalse();
    }

    @Test
    void the_area_closing_at_the_end_of_the_admin_login_frees_a_held_lock() {
        var alice = resident();
        alice.takesControl();

        alice.page.minutePassesAt(Instant.now().plus(Duration.ofMinutes(16)));

        assertThat(lock.holder().peek()).isNull();
    }

    @Test
    void the_end_of_the_admin_login_is_taken_again_after_every_call() {
        livesHere(BOB);
        var first = Instant.now().plus(Duration.ofMinutes(3));
        when(people.adminUntil()).thenReturn(Optional.of(first));
        var alice = resident();
        alice.opensTheAdminArea();
        when(people.adminUntil()).thenReturn(Optional.of(first.plus(Duration.ofMinutes(10)))); // logged in again elsewhere

        alice.page.selectTab("Users");

        alice.page.minutePassesAt(first.plusSeconds(1));
        assertThat(alice.page.showsAdminArea()).isTrue();
        alice.page.minutePassesAt(first.plus(Duration.ofMinutes(10)));
        assertThat(alice.page.showsAdminArea()).isFalse();
    }

    // who gets no people

    @Test
    void a_viewers_a_lan_callers_and_a_refused_page_never_ask_for_the_people() {
        var bob = viewer();
        bob.opensTheAdminArea();
        bob.switchesLanguage();
        var carol = lanViewer();
        carol.switchesLanguage();
        var dora = viewer();
        dora.page.openAfterRefusedAdminLogin();
        var eve = viewer();
        eve.page.openAfterAdminLogin(Duration.ofSeconds(40)); // back, but not as admin

        for (var person : List.of(bob, carol, dora, eve)) {
            assertThat(person.page.showsAdminArea()).isFalse();
            assertThat(person.page.showsValues()).isTrue();
        }
        verifyNoInteractions(people);
    }

    @Test
    void an_admin_login_that_ran_out_closes_the_area_instead_of_showing_people() {
        var login = new AdminLogin("alice@example.com");
        var alice = resident(login);
        alice.takesControl();

        login.runsOut();
        alice.page.selectTab("Users");

        verify(people, never()).list();
        assertThat(alice.page.showsAdminArea()).isFalse();
        assertThat(alice.page.showsValues()).isTrue();
        assertThat(alice.page.notification()).isEqualTo(RAN_OUT);
        assertThat(lock.holder().peek()).isNull();

        alice.opensTheAdminArea(); // now like any viewer
        assertThat(alice.page.requestedLocation()).isEqualTo("/admin");
        assertThat(alice.page.showsAdminArea()).isFalse();
    }

    @Test
    void take_control_after_the_admin_login_ran_out_closes_the_area() {
        var login = new AdminLogin("alice@example.com");
        var alice = resident(login);
        alice.opensTheAdminArea();

        login.runsOut();
        alice.takesControl();

        assertThat(lock.holder().peek()).isNull();
        assertThat(alice.page.showsAdminArea()).isFalse();
        assertThat(alice.page.notification()).isEqualTo(RAN_OUT);
        alice.opensTheAdminArea();
        assertThat(alice.page.requestedLocation()).isEqualTo("/admin");
    }

    /** The Worker's fresh look at the admins group refuses alice while this app still counts her as admin. */
    @Test
    void an_admin_the_worker_refuses_loses_the_area_and_the_people_and_is_sent_to_the_admin_login() {
        livesHere(BOB);
        when(people.approve(anyString())).thenReturn(Outcome.NOT_ADMIN);
        when(people.set(anyString(), any())).thenReturn(Outcome.NOT_ADMIN);
        when(people.remove(anyString())).thenReturn(Outcome.NOT_ADMIN);
        List<Consumer<HeatingPage>> calls = List.of(
                page -> {
                    page.clickUserAction("bob@example.com", "Make admin");
                    page.confirms();
                },
                page -> {
                    page.clickUserAction("bob@example.com", "Remove");
                    page.confirms();
                },
                page -> {
                    page.letsIn("erin@example.com");
                    page.confirms();
                },
                page -> {
                    when(people.list()).thenReturn(new Listing(Outcome.NOT_ADMIN, List.of(), false));
                    page.clickRefreshUsers();
                });
        for (var call : calls) {
            var alice = inUsers();
            alice.page.requestedLocation(); // drop what the page ran on opening
            assertThat(alice.page.holds("bob@example.com")).isTrue();
            clearInvocations(people);

            call.accept(alice.page);

            assertThat(alice.page.showsAdminArea()).isFalse();
            assertThat(alice.page.showsValues()).isTrue();
            assertThat(alice.page.showsUsers()).isFalse();
            assertThat(alice.page.holds("bob@example.com")).isFalse();
            assertThat(alice.page.notifications()).containsExactly(RAN_OUT);
            verify(people, atMostOnce()).list(); // only the refresh itself

            clearInvocations(people);
            alice.opensTheAdminArea(); // she still has ROLE_ADMIN here: the page remembers the refusal
            verifyNoInteractions(people);
            assertThat(alice.page.requestedLocation()).isEqualTo("/admin");
            assertThat(alice.page.remembersTheWishForTheAdminArea()).isTrue();
            assertThat(alice.page.showsAdminArea()).isFalse();
        }

        var alice = inUsers(); // refused at once when the tab opens
        assertThat(alice.page.showsAdminArea()).isFalse();
        assertThat(alice.page.notifications()).containsExactly(RAN_OUT);
    }

    // the people

    @Test
    void lists_everyone_with_their_role_and_only_the_buttons_that_fit() {
        livesHere(ANNA, ALICE, CARL, BOB, DAVE);
        var alice = inUsers();

        var rows = alice.page.users();
        assertThat(rows).hasSize(5);
        assertThat(rows.get(0)).startsWith("Anna, anna@example.com, last login ").endsWith(" | Fixed admin | ");
        assertThat(rows.get(1)).startsWith("Alice, Alice@Example.com, last login ").endsWith(" | Admin | "); // her own
        assertThat(rows.get(2)).isEqualTo("carl, carl@example.com | Admin | Make viewer, Remove");
        assertThat(rows.get(3)).startsWith("Bob, bob@example.com, last login ").endsWith(" | Viewer | Make admin, Remove");
        assertThat(rows.get(4)).startsWith("dave, dave@example.com, tried to log in ").contains("2026")
                .endsWith(" | Pending | Approve, Reject");
        assertThat(alice.page.showsALock(0)).isTrue();
        assertThat(alice.page.showsALock(1)).isFalse();
        assertThat(alice.page.showsText("tried to sign in with Apple or Google during the last 7 days")).isTrue();
    }

    @Test
    void names_and_emails_are_text_never_markup() {
        livesHere(new Person("m@example.com", "<b>Mallory</b>", Role.VIEWER, false, null, null, List.of()));

        assertThat(inUsers().page.users()).singleElement().asString().startsWith("<b>Mallory</b>, m@example.com");
    }

    @Test
    void every_action_asks_once_with_the_full_address_then_acts_and_loads_the_list_again() {
        livesHere(CARL, BOB, DAVE);
        when(people.approve(anyString())).thenReturn(Outcome.OK);
        when(people.set(anyString(), any())).thenReturn(Outcome.OK);
        when(people.remove(anyString())).thenReturn(Outcome.OK);
        var alice = inUsers();

        alice.page.clickUserAction("dave@example.com", "Approve");
        assertThat(alice.page.confirmQuestion()).startsWith("Let dave@example.com in?")
                .contains("Last try to sign in: ", "2026", "with google.");
        verify(people, never()).approve(anyString());
        alice.page.confirms();
        assertThat(alice.page.confirmQuestion()).isEmpty();
        verify(people).approve("dave@example.com");
        verify(people, times(2)).list();

        alice.page.clickUserAction("bob@example.com", "Make admin");
        assertThat(alice.page.confirmQuestion()).startsWith("Make bob@example.com an admin?")
                .doesNotContain("Last try");
        alice.page.confirms();
        verify(people).set("bob@example.com", Role.ADMIN);

        alice.page.clickUserAction("carl@example.com", "Make viewer");
        assertThat(alice.page.confirmQuestion()).startsWith("Make carl@example.com a viewer?");
        alice.page.confirms();
        verify(people).set("carl@example.com", Role.VIEWER);

        alice.page.clickUserAction("bob@example.com", "Remove");
        assertThat(alice.page.confirmQuestion()).startsWith("Remove bob@example.com?")
                .contains("signed out everywhere at once");
        verify(people, never()).remove(anyString());
        alice.page.confirms();
        verify(people).remove("bob@example.com");

        alice.page.clickUserAction("dave@example.com", "Reject");
        assertThat(alice.page.confirmQuestion()).startsWith("Reject dave@example.com?").contains("with google.");
        alice.page.confirms();
        verify(people).remove("dave@example.com");

        verify(people, times(6)).list();
        verify(people, times(1)).approve(anyString());
        verify(people, times(2)).set(anyString(), any());
        verify(people, times(2)).remove(anyString());
        assertThat(alice.page.notifications()).containsOnly("Done.").hasSize(5);
    }

    @Test
    void a_valid_address_is_let_in_once_and_the_list_loads_again() {
        when(people.approve(anyString())).thenReturn(Outcome.OK);
        var alice = inUsers();

        alice.page.letsIn("  Erin@Example.com ");
        assertThat(alice.page.confirmQuestion()).startsWith("Let erin@example.com in?");
        verify(people, never()).approve(anyString());
        alice.page.confirms();

        verify(people, times(1)).approve("erin@example.com");
        verify(people, never()).set(anyString(), any());
        verify(people, times(2)).list();
        assertThat(alice.page.letInField()).isEmpty();
        assertThat(alice.page.letInError()).isEmpty();
    }

    @Test
    void enter_in_the_address_field_does_the_same_as_its_button_and_asks_once() {
        var alice = inUsers();
        alice.page.pressesEnterOutsideTheField();
        assertThat(alice.page.letInError()).isEmpty(); // only in the field

        alice.page.letsInWithEnter("erin");
        assertThat(alice.page.letInError()).isEqualTo("Please enter a full email address.");

        alice.page.letsInWithEnter("erin@example.com");
        alice.page.letsInWithEnter("erin@example.com"); // pressed twice
        assertThat(alice.page.openQuestions()).isEqualTo(1);
        assertThat(alice.page.confirmQuestion()).startsWith("Let erin@example.com in?");
        verify(people, never()).approve(anyString());
    }

    @Test
    void an_address_that_was_not_let_in_stays_in_the_field() {
        when(people.approve(anyString())).thenReturn(Outcome.UNAVAILABLE);
        var alice = inUsers();

        alice.page.letsIn("erin@example.com");
        alice.page.confirms();

        assertThat(alice.page.letInField()).isEqualTo("erin@example.com");
    }

    @Test
    void a_typed_address_and_its_error_survive_a_language_switch() {
        var alice = inUsers();
        alice.page.letsIn("erin@example");

        alice.switchesLanguage();
        assertThat(alice.page.letInField()).isEqualTo("erin@example");
        assertThat(alice.page.letInError()).isEqualTo("Bitte gib eine vollständige E-Mail-Adresse ein.");

        alice.page.letsIn("erin@example.com"); // valid now, the question is cancelled by the switch
        alice.switchesLanguage();
        assertThat(alice.page.letInField()).isEqualTo("erin@example.com");
        assertThat(alice.page.letInError()).isEmpty();
    }

    @Test
    void the_focus_goes_to_refresh_when_an_action_replaced_the_rows() {
        livesHere(BOB);
        when(people.set(anyString(), any())).thenReturn(Outcome.OK);
        var alice = inUsers();

        alice.page.clickUserAction("bob@example.com", "Make admin");
        alice.page.confirms();

        assertThat(alice.page.refreshHasTheFocus()).isTrue();
    }

    @Test
    void a_pending_person_without_a_login_method_shows_only_the_time_of_the_try() {
        livesHere(new Person("dave@example.com", null, Role.PENDING, false, null, TIME, List.of()));
        var alice = inUsers();

        alice.page.clickUserAction("dave@example.com", "Approve");

        assertThat(alice.page.confirmQuestion()).contains("Last try to sign in: ").doesNotContain("with").endsWith(".");
    }

    @Test
    void an_invalid_address_calls_nothing_and_shows_the_error_on_the_field() {
        var alice = inUsers();

        for (String bad : List.of("", "erin", "erin@example", "erin @example.com", "a/b@example.com")) {
            alice.page.letsIn(bad);
            assertThat(alice.page.letInError()).as(bad).isEqualTo("Please enter a full email address.");
            assertThat(alice.page.confirmQuestion()).as(bad).isEmpty();
        }
        verify(people, never()).approve(anyString());
        verify(people, times(1)).list();

        alice.page.letsIn("erin@example.com");
        assertThat(alice.page.letInError()).isEmpty();
    }

    @Test
    void every_button_that_asks_for_a_change_is_off_from_the_click_to_the_answer() {
        livesHere(CARL, BOB, DAVE);
        var alice = inUsers();
        alice.page.clickUserAction("bob@example.com", "Remove");

        assertThat(alice.page.everyUserActionIsDisabledOnClick()).isTrue();

        alice.page.cancels();
        alice.page.clickUserAction("bob@example.com", "Remove"); // on again after the answer
        assertThat(alice.page.confirmQuestion()).startsWith("Remove bob@example.com?");
    }

    @Test
    void shows_the_members_and_a_note_when_the_pending_people_could_not_be_read() {
        when(people.list()).thenReturn(new Listing(Outcome.OK, List.of(BOB), true));
        var alice = inUsers();

        assertThat(alice.page.users()).hasSize(1);
        assertThat(alice.page.usersProblem()).startsWith("Pending people could not be read right now");

        livesHere(BOB);
        alice.page.clickRefreshUsers();
        assertThat(alice.page.usersProblem()).isEmpty();
    }

    @Test
    void cancelling_the_question_changes_nothing() {
        livesHere(BOB);
        var alice = inUsers();

        for (String action : List.of("Remove", "Make admin")) {
            alice.page.clickUserAction("bob@example.com", action);
            alice.page.cancels();
            assertThat(alice.page.confirmQuestion()).isEmpty();
        }

        verify(people, never()).remove(anyString());
        verify(people, never()).set(anyString(), any());
        verify(people, times(1)).list();
    }

    @Test
    void says_what_came_of_an_action_that_did_not_work_and_loads_the_list_again() {
        livesHere(BOB);
        when(people.set(anyString(), any())).thenReturn(Outcome.FIXED, Outcome.GONE, Outcome.UNAVAILABLE, Outcome.SELF);
        var alice = inUsers();

        for (int i = 0; i < 4; i++) {
            alice.page.clickUserAction("bob@example.com", "Make admin");
            alice.page.confirms();
        }

        assertThat(alice.page.notifications()).containsExactlyInAnyOrder(
                "This admin is fixed and cannot be changed here.", "This person is no longer in the list.",
                "Cloudflare did not confirm the change. Please check the list.", "You cannot change your own access.");
        verify(people, times(5)).list();
    }

    @Test
    void says_when_user_management_is_not_set_up_or_the_list_could_not_be_loaded() {
        when(people.list()).thenReturn(new Listing(Outcome.OFF, List.of(), false));
        var off = inUsers();
        assertThat(off.page.usersProblem()).isEqualTo("User management is not set up yet.");
        assertThat(off.page.showsUsers()).isFalse();

        when(people.list()).thenReturn(new Listing(Outcome.UNAVAILABLE, List.of(), false));
        var alice = inUsers();
        assertThat(alice.page.usersProblem()).startsWith("The list could not be loaded.");
        assertThat(alice.page.showsUsers()).isFalse();

        livesHere(BOB);
        alice.page.clickRefreshUsers();
        assertThat(alice.page.usersProblem()).isEmpty();
        assertThat(alice.page.users()).hasSize(1);
    }

    // texts

    @Test
    void the_three_translation_files_have_the_same_keys_and_german_is_the_default() throws IOException {
        var standard = texts("");
        assertThat(texts("_de")).isEqualTo(standard);
        assertThat(texts("_en").keySet()).isEqualTo(standard.keySet());
        for (Outcome outcome : Outcome.values()) {
            if (outcome != Outcome.NOT_ADMIN) { // that one closes the area
                assertThat(standard).containsKey("users.outcome." + outcome);
            }
        }
    }

    private static Properties texts(String language) throws IOException {
        var texts = new Properties();
        try (var in = People.class.getResourceAsStream("/vaadin-i18n/translations" + language + ".properties")) {
            texts.load(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8));
        }
        return texts;
    }
}

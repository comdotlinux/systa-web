// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.comdotlinux.stouch.ui;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.Key;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.shared.DisableOnClickMode;
import com.vaadin.flow.component.textfield.EmailField;
import io.github.comdotlinux.People;
import io.github.comdotlinux.People.Listing;
import io.github.comdotlinux.People.Outcome;
import io.github.comdotlinux.People.Person;
import io.github.comdotlinux.People.Role;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * The people of the house in the admin area: who may view, who is admin, who waits for access, and what an admin can
 * change about it. {@link People} checks the admin role on every call. What it returns is personal: it stays in this
 * component, never in a shared signal, a session attribute or the log, and is shown as text, never as HTML. The page
 * keeps this component when it is rebuilt in the other language, and with it the last loaded list.
 */
class Users extends Div {

    private final People people;
    /** Called when the caller is no longer admin. */
    private final Runnable ranOut;
    /** Called after the Worker was asked: the admin login may end at another time now. */
    private final Runnable asked;
    private Grid<Person> grid;
    private Span about;
    private Span problem;
    private Button refresh;
    private EmailField email;
    private Div letIn;
    /** What the grid shows; null before the first answer. */
    private Listing listing;
    private Dialog question;
    /** Whose page this is: their own row has no buttons. */
    private String caller = "";

    Users(People people, Runnable ranOut, Runnable asked) {
        this.people = people;
        this.ranOut = ranOut;
        this.asked = asked;
        addClassName("users-tab");
        // a rebuild or the area closing must not leave a question behind that nobody can see the row of
        addDetachListener(e -> {
            if (question != null) {
                question.close();
            }
        });
        build();
    }

    /** The same people and typed address in the page's language now, without asking for them again. */
    void rebuild() {
        String typed = email.getValue();
        boolean invalid = email.isInvalid();
        removeAll();
        build();
        email.setValue(typed);
        markEmail(invalid);
        show();
    }

    private void build() {
        about = new Span(getTranslation("users.about"));
        about.addClassName("about");
        problem = new Span();
        problem.addClassName("problem");
        problem.getElement().setAttribute("role", "status");
        refresh = new Button(getTranslation("users.refresh"), VaadinIcon.REFRESH.create(), e -> load());
        refresh.addClassName("refresh");
        refresh.setDisableOnClick(DisableOnClickMode.UNTIL_RESPONSE);
        refresh.addThemeVariants(ButtonVariant.TERTIARY, ButtonVariant.SMALL);
        var head = new Div(about, problem, refresh);
        head.addClassName("users-head");

        // an email code goes only to addresses already let in, so those people never show up as pending
        email = new EmailField();
        email.setLabel(getTranslation("users.email"));
        email.setManualValidation(true);
        var add = new Button(getTranslation("users.let-in"), e -> letIn());
        add.addClassName("let-in-button");
        add.setDisableOnClick(DisableOnClickMode.UNTIL_RESPONSE);
        // the typed address reaches the server only when the field loses the focus: before the shortcut runs
        add.addClickShortcut(Key.ENTER).listenOn(email).resetFocusOnActiveElement();
        letIn = new Div(email, add);
        letIn.addClassName("let-in");

        grid = new Grid<>();
        grid.addClassName("users");
        grid.addThemeVariants(GridVariant.NO_BORDER, GridVariant.WRAP_CELL_CONTENT);
        grid.setSelectionMode(Grid.SelectionMode.NONE);
        grid.setAllRowsVisible(true);
        grid.setAriaLabel(getTranslation("admin.users"));
        // the part names let styles.css wrap a row's cells on a phone
        grid.addComponentColumn(this::person).setKey("person").setHeader(getTranslation("users.person")).setFlexGrow(1)
                .setPartNameGenerator(p -> "person-cell");
        grid.addComponentColumn(this::role).setKey("role").setHeader(getTranslation("users.role")).setAutoWidth(true)
                .setFlexGrow(0).setPartNameGenerator(p -> "role-cell");
        grid.addComponentColumn(this::actions).setKey("actions").setHeader(getTranslation("users.actions"))
                .setAutoWidth(true).setFlexGrow(0)
                .setPartNameGenerator(p -> locked(p) ? "actions-cell no-actions" : "actions-cell");
        add(head, letIn, grid);
    }

    /** Asks for the people again and shows them, or why there are none. */
    void load() {
        listing = people.list();
        asked.run();
        if (listing.outcome() == Outcome.NOT_ADMIN) {
            ranOut.run();
        } else {
            show();
        }
    }

    private void show() {
        caller = People.caller();
        grid.setItems(listing.people());
        grid.recalculateColumnWidths(); // the widths follow the buttons and badges of these people
        boolean loaded = listing.outcome() == Outcome.OK;
        grid.setVisible(loaded);
        about.setVisible(loaded);
        letIn.setVisible(loaded);
        // emptied, never hidden: screen readers announce a text only in an element that was there before it
        problem.setText(loaded && !listing.pendingFailed() ? ""
                : getTranslation(listing.outcome() == Outcome.OFF ? "users.off"
                        : loaded ? "users.pending-failed" : "users.unavailable"));
        refresh.setVisible(listing.outcome() != Outcome.OFF);
    }

    /** Lets in the person with the typed address, whether they tried before or not. */
    private void letIn() {
        var valid = People.valid(email.getValue());
        markEmail(valid.isEmpty());
        valid.ifPresent(address -> ask("approve", getTranslation("users.let-in"), address, null, () -> {
            Outcome outcome = people.approve(address);
            if (outcome == Outcome.OK) {
                email.clear();
            }
            return outcome;
        }));
    }

    private void markEmail(boolean invalid) {
        email.setErrorMessage(invalid ? getTranslation("users.outcome.INVALID") : null);
        email.setInvalid(invalid);
    }

    private Component person(Person p) {
        var name = new Span(nameOf(p));
        name.addClassName("name");
        var email = new Span(p.email());
        email.addClassName("email");
        var box = new Div(name, email);
        box.addClassName("person");
        Instant time = p.role() == Role.PENDING ? p.lastTry() : p.lastLogin();
        if (time != null) {
            var seen = new Span(getTranslation(p.role() == Role.PENDING ? "users.last-try" : "users.last-login", time(time)));
            seen.addClassName("seen");
            box.add(seen);
        }
        return box;
    }

    private String time(Instant time) {
        return DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(getLocale())
                .withZone(ZoneId.systemDefault()).format(time);
    }

    private static String nameOf(Person p) {
        return p.name() != null ? p.name() : p.email().substring(0, Math.max(p.email().indexOf('@'), 0));
    }

    private Component role(Person p) {
        String role = p.fixed() ? "FIXED" : p.role().name();
        var badge = new Span(new Span(getTranslation("users.role." + role)));
        badge.addClassNames("role", role.toLowerCase(Locale.ROOT));
        if (p.fixed()) {
            badge.addComponentAsFirst(VaadinIcon.LOCK.create());
        }
        return badge;
    }

    /** Fixed admins and the caller's own row can't be changed here; the Worker and {@link People} refuse it too. */
    private boolean locked(Person p) {
        return p.fixed() || p.email().toLowerCase(Locale.ROOT).equals(caller);
    }

    private Component actions(Person p) {
        var box = new Div();
        box.addClassName("actions");
        if (locked(p)) {
            return box;
        }
        switch (p.role()) {
            case PENDING -> box.add(action("approve", p, () -> people.approve(p.email())),
                    action("reject", p, () -> people.remove(p.email())));
            case VIEWER -> box.add(action("make-admin", p, () -> people.set(p.email(), Role.ADMIN)),
                    action("remove", p, () -> people.remove(p.email())));
            case ADMIN -> box.add(action("make-viewer", p, () -> people.set(p.email(), Role.VIEWER)),
                    action("remove", p, () -> people.remove(p.email())));
        }
        return box;
    }

    private Button action(String action, Person p, Supplier<Outcome> act) {
        String label = getTranslation("users." + action);
        String tried = p.role() != Role.PENDING || p.lastTry() == null ? null
                : getTranslation(p.via().isEmpty() ? "users.tried" : "users.tried-with", time(p.lastTry()),
                        String.join(", ", p.via()));
        var button = new Button(label, e -> ask(action, label, p.email(), tried, act));
        button.setDisableOnClick(DisableOnClickMode.UNTIL_RESPONSE);
        button.addThemeVariants(ButtonVariant.SMALL);
        // a row's first button changes the role and has an outline, so every row starts on the header's edge
        if (action.equals("remove") || action.equals("reject")) {
            button.addThemeVariants(ButtonVariant.TERTIARY);
        }
        button.setAriaLabel(label + ": " + p.email());
        return button;
    }

    private static boolean takesAway(String action) {
        return !action.equals("approve") && !action.equals("make-admin");
    }

    /** Every change asks once, with the full address: a name alone can be anybody's. */
    private void ask(String action, String label, String address, String tried, Supplier<Outcome> act) {
        if (question != null) {
            question.close(); // Enter pressed twice asks once
        }
        var dialog = ScreenView.hint("confirm-dialog", label, getTranslation("users.ask." + action, address));
        if (tried != null) {
            dialog.add(new Paragraph(tried));
        }
        var yes = new Button(label, e -> {
            dialog.close();
            run(act);
        });
        yes.addClassName("confirm");
        yes.setDisableOnClick(DisableOnClickMode.UNTIL_RESPONSE); // the answer can take 35 seconds
        yes.addThemeVariants(ButtonVariant.PRIMARY);
        if (takesAway(action)) {
            yes.addThemeVariants(ButtonVariant.ERROR);
        }
        dialog.getFooter().add(new Button(getTranslation("users.cancel"), e -> dialog.close()), yes);
        question = dialog;
        dialog.open();
    }

    private void run(Supplier<Outcome> act) {
        Outcome outcome = act.get();
        if (outcome == Outcome.NOT_ADMIN) {
            ranOut.run();
            return;
        }
        Notification.show(getTranslation("users.outcome." + outcome));
        load();
        refresh.focus(); // the row whose button had it was replaced; ignored where the button is hidden
    }
}

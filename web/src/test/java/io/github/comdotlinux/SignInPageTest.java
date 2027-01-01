// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.comdotlinux;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** The sign-in page on its own, without a server; {@link ContainerAccessTest} has it behind the real filter. */
class SignInPageTest {

    @Test
    void the_page_still_answers_when_another_request_ended_the_session_first() throws Exception {
        // two tabs of one browser land here at the same moment: both see the session, the second finds it ended
        HttpSession session = mock(HttpSession.class);
        doThrow(new IllegalStateException("already invalidated")).when(session).invalidate();
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getSession(false)).thenReturn(session);

        assertThat(new SignInPage().page(request).getStatusCode()).isEqualTo(HttpStatus.OK);
    }
}

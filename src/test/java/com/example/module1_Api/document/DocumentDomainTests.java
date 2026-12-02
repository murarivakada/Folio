package com.example.module1_Api.document;

import com.example.module1_Api.document.domain.*;
import com.example.module1_Api.identity.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class DocumentDomainTests {
    private final UserAccount owner = account(1L, Role.AUTHOR);
    private final UserAccount reviewer = account(2L, Role.REVIEWER);

    @Test
    void enforcesLifecycleWithoutASpringContext() {
        var document = new Document("Policy", "Text", owner);
        assertThatThrownBy(() -> document.decide(Decision.APPROVED, null)).isInstanceOf(InvalidTransitionException.class);
        document.submitTo(reviewer);
        assertThatThrownBy(() -> document.editDraft("Changed", "Text")).isInstanceOf(InvalidTransitionException.class);
        document.decide(Decision.APPROVED, null);
        assertThat(document.getStatus()).isEqualTo(DocumentStatus.APPROVED);
        assertThatThrownBy(() -> document.submitTo(reviewer)).isInstanceOf(InvalidTransitionException.class);
        assertThatThrownBy(() -> document.decide(Decision.REJECTED, "Reason")).isInstanceOf(InvalidTransitionException.class);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t\n"})
    void rejectionRequiresReasonEvenWithoutHttpValidation(String comment) {
        var document = new Document("Policy", "Text", owner);
        document.submitTo(reviewer);
        assertThatThrownBy(() -> document.decide(Decision.REJECTED, comment)).isInstanceOf(IllegalArgumentException.class);
        assertThat(document.getStatus()).isEqualTo(DocumentStatus.IN_REVIEW);
    }

    @Test
    void rejectsSelfReviewAndAuthorAsReviewer() {
        var document = new Document("Policy", "Text", owner);
        assertThatThrownBy(() -> document.submitTo(owner)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> document.submitTo(account(1L, Role.REVIEWER))).isInstanceOf(IllegalArgumentException.class);
        assertThat(document.getStatus()).isEqualTo(DocumentStatus.DRAFT);
    }

    private UserAccount account(Long id, Role role) {
        var account = mock(UserAccount.class);
        when(account.getId()).thenReturn(id);
        when(account.getRole()).thenReturn(role);
        return account;
    }
}

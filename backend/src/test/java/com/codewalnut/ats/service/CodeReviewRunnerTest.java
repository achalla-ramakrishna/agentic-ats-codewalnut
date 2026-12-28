package com.codewalnut.ats.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.codewalnut.ats.client.CalendarException;
import com.codewalnut.ats.client.CodeReviewer;
import com.codewalnut.ats.client.SubmittedCode;
import com.codewalnut.ats.security.CompanyScope;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** ASMT-59: a finished sheet isn't lost when the independent check of it can't be done. */
class CodeReviewRunnerTest {

    private static final UUID ID = UUID.randomUUID();

    private final CodeReviewService reviews = mock(CodeReviewService.class);
    private final SubmittedCode code = mock(SubmittedCode.class);
    private final CodeReviewer reviewer = mock(CodeReviewer.class);

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void theSheetStaysWithoutItsCheck(boolean expected) {
        CodeReviewService.Job job = new CodeReviewService.Job(UUID.randomUUID(), "GREENFIELD", "https://github.com/example/starter", "v1.0", "https://github.com/asha/repo", 6, null);
        CodeReviewer.Result result = new CodeReviewer.Result(null, "model", 10L, 5L);
        when(reviews.job(ID)).thenReturn(job);
        when(code.starter(any(), any())).thenReturn(List.of());
        when(reviewer.review(any())).thenReturn(result);
        when(reviewer.check(any(), any())).thenThrow(expected ? new CalendarException("The AI is busy") : new IllegalStateException("Broken answer"));

        new CodeReviewRunner(reviews, code, reviewer, mock(CompanyScope.class), false).review(ID);

        verify(reviews).finished(eq(ID), eq(job), any(), eq(result), isNull());
        verify(reviews, never()).failed(any(), any(), anyBoolean());
    }
}

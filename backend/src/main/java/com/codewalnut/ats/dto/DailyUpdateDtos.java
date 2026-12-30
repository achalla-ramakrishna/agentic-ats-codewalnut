package com.codewalnut.ats.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** PIPE-68: the daily updates by email. */
public final class DailyUpdateDtos {

    private DailyUpdateDtos() {}

    /** everyone: a colleague who hears about all candidates; otherwise an agency that hears about its own. */
    public record Recipient(UUID id, String name, String email, List<String> cc, boolean everyone) {}

    public record RecipientRequest(@NotBlank @Size(max = 100) String name, @NotBlank @Size(max = 254) String email, @Size(max = 8) List<String> cc,
            boolean everyone) {}

    /** phone and jobTitle: only for a colleague. */
    public record UpdateRow(UUID applicationId, String name, String phone, String jobTitle, String status, String next, String notes) {}

    /**
     * revision: 0 while nothing was saved and it is made from the tracker each time; html: the email as it goes out, once it is saved.
     */
    public record Update(Recipient recipient, String subject, String intro, String closing, List<UpdateRow> rows, int revision, String savedBy,
            Instant savedAt, String sentBy, Instant sentAt, String html) {}

    /** mayManage: may choose who gets one. */
    public record Updates(LocalDate day, boolean mailConnected, boolean mayManage, List<Update> updates) {}

    public record RowRequest(@NotNull UUID applicationId, @Size(max = 300) String status, @Size(max = 600) String next, @Size(max = 2000) String notes) {}

    public record SaveRequest(@NotBlank @Size(max = 200) String subject, @Size(max = 2000) String intro, @Size(max = 2000) String closing,
            @NotNull @Size(max = 200) List<@Valid RowRequest> rows) {}

    /** revision: of the email that was looked at and approved. */
    public record SendRequest(int revision) {}
}

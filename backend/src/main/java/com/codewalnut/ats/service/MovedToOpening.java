package com.codewalnut.ats.service;

import java.util.UUID;

/** An application went to another opening (PIPE-11): its résumé is scored again, for that one. */
public record MovedToOpening(UUID applicationId) {}

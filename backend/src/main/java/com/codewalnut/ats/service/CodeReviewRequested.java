package com.codewalnut.ats.service;

import java.util.UUID;

/** ASMT-58: a code review (by its id) should start once this is saved. */
public record CodeReviewRequested(UUID reviewId) {}

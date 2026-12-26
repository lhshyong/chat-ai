package com.picosoft.assistant.core.confirmation.repository;

import java.util.Optional;

import com.picosoft.assistant.core.confirmation.dto.PendingConfirmation;

/** Holds paused turns until the user decides. */
public interface PendingConfirmationStore {

    void put(PendingConfirmation pending);

    /** Removes and returns the pending turn, so a decision is applied at most once. */
    Optional<PendingConfirmation> take(String id);
}

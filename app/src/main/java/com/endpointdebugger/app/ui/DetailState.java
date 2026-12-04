package com.endpointdebugger.app.ui;

import java.util.Objects;

/** Decides when the detail pane must be rebuilt, so periodic refreshes do not reset its scroll and selection. */
final class DetailState {
    private Long shownSeq;

    /** True if message {@code seq} (null for none) is not what the pane already shows; records it as shown. */
    boolean shouldRebuild(Long seq) {
        if (Objects.equals(seq, shownSeq)) {
            return false;
        }
        shownSeq = seq;
        return true;
    }
}

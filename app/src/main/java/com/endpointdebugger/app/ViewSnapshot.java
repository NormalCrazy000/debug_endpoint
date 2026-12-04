package com.endpointdebugger.app;

import com.endpointdebugger.core.model.CapturedMessage;
import java.util.List;
import java.util.Map;

/**
 * What the UI shows at one refresh. {@code status} is one of "disconnected",
 * "waiting for messages", "receiving" or "paused".
 */
public record ViewSnapshot(List<CapturedMessage> rows, long received, long dropped, double ratePerSecond,
                           String status, Map<String, String> sessionInfo) {}

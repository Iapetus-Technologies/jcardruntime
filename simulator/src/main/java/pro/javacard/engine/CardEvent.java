// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package pro.javacard.engine;

import java.util.List;

/** Immutable host diagnostics. No APDU data, exception messages or key material. */
public record CardEvent(JavaCardVersion target, int command, String protocol, String selectedAid,
                        List<String> installedAids, int statusWord, byte transactionDepth,
                        int persistentBytes, int resetBytes, int deselectBytes,
                        String exceptionType, Integer reason, String source) {
    public CardEvent {
        installedAids = List.copyOf(installedAids);
    }
}

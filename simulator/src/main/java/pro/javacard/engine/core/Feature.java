// SPDX-FileCopyrightText: 2026 Martin Paljak <martin@martinpaljak.net>
// Modified by JCardRuntime contributors in 2026.
// SPDX-License-Identifier: Apache-2.0
package pro.javacard.engine.core;

// Class mangling features: what gets injected into applet classes at load time
public enum Feature {
    MARKER,
    TRACE,
    CALLS,
    FAULTY
}

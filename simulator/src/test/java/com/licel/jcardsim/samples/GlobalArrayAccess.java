// SPDX-FileCopyrightText: 2022 Licel Corporation.
// Modified by JCardRuntime contributors in 2026.
// SPDX-License-Identifier: Apache-2.0
package com.licel.jcardsim.samples;

import javacard.framework.Shareable;
import org.globalplatform.GPRegistryEntry;

/**
 * Grants access to the global array.
 */
public interface GlobalArrayAccess extends Shareable {
    void update(byte[] copy);
    Object getGlobalArrayRef(GPRegistryEntry caller);
}

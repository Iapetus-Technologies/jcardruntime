// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package pro.javacard.engine.globalplatform;

/** Applet API selection only. Card management and secure channels are independent. */
public enum GlobalPlatformProfile {
    CURRENT("current"),
    API_1_6("api-1.6"),
    API_1_8("api-1.8");

    private final String id;

    GlobalPlatformProfile(String id) {
        this.id = id;
    }

    public static GlobalPlatformProfile parse(String id) {
        for (var profile : values()) {
            if (profile.id.equals(id)) {
                return profile;
            }
        }
        throw new IllegalArgumentException("Unknown GlobalPlatform profile " + id + " (choose current, api-1.6 or api-1.8)");
    }

    @Override
    public String toString() {
        return id;
    }
}

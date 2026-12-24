// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package pro.javacard.engine;

/** Oracle 26.1 API selection. The Java Card version word stays 3.2. */
public enum Preview {
    NONE("none"), FINAL("final"), ALL("all");

    private final String id;

    Preview(String id) {
        this.id = id;
    }

    public static Preview parse(String value) {
        for (var preview : values()) {
            if (preview.id.equals(value)) {
                return preview;
            }
        }
        throw new IllegalArgumentException("Unknown preview selection (choose none, final or all)");
    }

    public void validate(JavaCardVersion version) {
        if (this != NONE && version != JavaCardVersion.JC_3_2) {
            throw new IllegalArgumentException("Preview requires Java Card 3.2");
        }
    }

    @Override
    public String toString() {
        return id;
    }
}

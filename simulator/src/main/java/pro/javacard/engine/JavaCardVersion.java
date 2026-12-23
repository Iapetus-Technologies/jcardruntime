// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package pro.javacard.engine;

/** Applet API target. The card version word does not encode the maintenance release. */
public enum JavaCardVersion {
    JC_3_0_4("3.0.4", 0x0300),
    JC_3_0_5("3.0.5", 0x0300),
    JC_3_1("3.1.0", 0x0301),
    JC_3_2("3.2.0", 0x0302);

    private final String sdkVersion;
    private final short versionWord;

    JavaCardVersion(String sdkVersion, int versionWord) {
        this.sdkVersion = sdkVersion;
        this.versionWord = (short) versionWord;
    }

    public String sdkVersion() {
        return sdkVersion;
    }

    public short versionWord() {
        return versionWord;
    }

    public static JavaCardVersion parse(String value) {
        for (var target : values()) {
            if (target.sdkVersion.equals(value) || target.toString().equals(value)) {
                return target;
            }
        }
        throw new IllegalArgumentException("Unknown Java Card target " + value + " (choose 3.0.4, 3.0.5, 3.1 or 3.2)");
    }

    @Override
    public String toString() {
        return sdkVersion.endsWith(".0") ? sdkVersion.substring(0, 3) : sdkVersion;
    }
}

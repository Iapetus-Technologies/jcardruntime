// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package pro.javacard.engine.globalplatform;

import com.licel.jcardsim.utils.AIDUtil;
import pro.javacard.tlv.TLV;
import pro.javacard.tlv.Tag;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.Properties;
import java.util.Set;

/** Immutable initial card settings. The live registry owns subsequent personalization changes. */
public record CardProfile(String id, String issuerAid, String cplc, String atr, boolean exposeCplc,
                          int maxCommandData, boolean advertiseGp231, int persistentBytes,
                          int resetBytes, int deselectBytes) {
    public CardProfile(String id, String issuerAid, String cplc, String atr, boolean exposeCplc,
                       int maxCommandData, boolean advertiseGp231) {
        this(id, issuerAid, cplc, atr, exposeCplc, maxCommandData, advertiseGp231,
                Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE);
    }

    private static final HexFormat HEX = HexFormat.of().withUpperCase();
    private static final Set<String> FIELDS = Set.of("id", "issuerAid", "cplc", "atr", "exposeCplc",
            "maxCommandData", "advertiseGp231", "persistentBytes", "resetBytes", "deselectBytes");
    public static final CardProfile DEFAULT = new CardProfile("current",
            HEX.formatHex(AIDUtil.bytes(SecurityDomainApplet.OPEN_AID)),
            HEX.formatHex(SecurityDomainApplet.DEFAULT_CPLC), "", true, 255, false);

    public CardProfile {
        if (persistentBytes < 0 || resetBytes < 0 || deselectBytes < 0) {
            throw new IllegalArgumentException("Memory limits must be nonnegative");
        }
        if (!id.matches("[a-zA-Z0-9._-]{1,64}")) {
            throw new IllegalArgumentException("Invalid card profile id");
        }
        var aid = AIDUtil.create(HEX.parseHex(issuerAid));
        if (aid.equals(SecurityDomainApplet.SSD_PACKAGE_AID) || aid.equals(SecurityDomainApplet.SSD_MODULE_AID)
                || aid.equals(EngineCRSApplet.CRS_PACKAGE_AID) || aid.equals(EngineCRSApplet.CRS_AID)) {
            throw new IllegalArgumentException("Issuer AID collides with a built-in package or applet");
        }
        if (HEX.parseHex(cplc).length != 42) {
            throw new IllegalArgumentException("CPLC must contain 42 bytes without tag or length");
        }
        if (!atr.isEmpty()) {
            var bytes = HEX.parseHex(atr);
            if (bytes.length < 2 || bytes.length > 33 || (bytes[0] != 0x3B && bytes[0] != 0x3F)) {
                throw new IllegalArgumentException("ATR must contain 2 to 33 bytes starting with 3B or 3F");
            }
        }
        if (maxCommandData < 32 || maxCommandData > 255) {
            throw new IllegalArgumentException("Security Domain command data limit must be 32 to 255 bytes");
        }
    }

    public static CardProfile load(Path path) throws IOException {
        var fields = new Properties();
        try (var reader = Files.newBufferedReader(path)) {
            fields.load(reader);
        }
        for (String name : fields.stringPropertyNames()) {
            if (!FIELDS.contains(name)) {
                throw new IllegalArgumentException("Unknown card profile property " + name);
            }
        }
        return new CardProfile(fields.getProperty("id", ""), fields.getProperty("issuerAid", DEFAULT.issuerAid),
                fields.getProperty("cplc", DEFAULT.cplc), fields.getProperty("atr", ""),
                flag(fields, "exposeCplc", true), Integer.parseInt(fields.getProperty("maxCommandData", "255")),
                flag(fields, "advertiseGp231", false), limit(fields, "persistentBytes"),
                limit(fields, "resetBytes"), limit(fields, "deselectBytes"));
    }

    private static int limit(Properties fields, String name) {
        return Integer.parseInt(fields.getProperty(name, Integer.toString(Integer.MAX_VALUE)));
    }

    private static boolean flag(Properties props, String key, boolean fallback) {
        return switch (props.getProperty(key, Boolean.toString(fallback))) {
            case "true" -> true;
            case "false" -> false;
            default -> throw new IllegalArgumentException(key + " must be true or false");
        };
    }

    // GPC 2.3.1 Appendix H, format 2. The SD wraps this value in tag 66 for GET DATA.
    byte[] cardData(SCP03SecureChannel channel) {
        var oid = Tag.ber(0x06);
        return TLV.build(GPData.CARD_RECOGNITION_DATA.tag())
                .add(oid, HEX.parseHex("2A864886FC6B01"))
                .add(TLV.build(Tag.ber(0x60)).add(oid, HEX.parseHex("2A864886FC6B02020301")))
                .add(TLV.build(Tag.ber(0x63)).add(oid, HEX.parseHex("2A864886FC6B03")))
                .add(TLV.build(Tag.ber(0x64)).add(oid, HEX.parseHex("2A864886FC6B0403" + HEX.toHexDigits(channel.option()))))
                .encode();
    }
}

// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package pro.javacard.engine.globalplatform;

import apdu4j.core.CommandAPDU;
import com.licel.jcardsim.samples.HelloWorldApplet;
import com.licel.jcardsim.utils.AIDUtil;
import org.testng.annotations.Test;
import pro.javacard.engine.JavaCardEngine;
import pro.javacard.gp.GPException;
import pro.javacard.tlv.TLV;

import java.nio.file.Files;
import java.util.HexFormat;

import static org.testng.Assert.*;

public class CardProfileTest {
    private static final HexFormat HEX = HexFormat.of().withUpperCase();
    private static final String ISSUER = "A000000151123456";
    private static final String CPLC = "1234".repeat(21);

    private static CardProfile profile(boolean visible) {
        return new CardProfile("demo", ISSUER, CPLC, "3B00", visible, 128, true);
    }

    @Test
    public void discoveryAndLimits() throws Exception {
        for (boolean s16 : new boolean[]{false, true}) {
            var card = new JavaCardEngine.Builder().withCardProfile(profile(true)).withSCP(new SCPConfig.SCP03(s16)).build();
            assertEquals(HEX.formatHex(card.getATR()), "3B00");
            try (var session = card.connect("*", true)) {
                assertEquals(HEX.formatHex(session.transceive(AIDUtil.select(AIDUtil.create(ISSUER)).getBytes())),
                        "6F108408" + ISSUER + "A5049F6501809000");
                assertEquals(HEX.formatHex(session.transceive(HEX.parseHex("80CA9F7F00"))), "9F7F2A" + CPLC + "9000");
                assertEquals(HEX.formatHex(session.transceive(HEX.parseHex("80CA006600"))),
                        "6631732F06072A864886FC6B01600C060A2A864886FC6B02020301"
                        + "630906072A864886FC6B03640B06092A864886FC6B0403" + (s16 ? "71" : "70") + "9000");
                assertEquals(session.transmit(new CommandAPDU(0x80, 0xE4, 0, 0, new byte[129])).getSW(), 0x6700);
                assertEquals(session.transmit(new CommandAPDU(0x80, 0xE4, 0, 0, new byte[128])).getSW(), 0x6982);
            }
            try (var session = card.connect()) {
                var gp = GPTestUtils.openIsd(session);
                assertEquals(expectThrows(GPException.class, () -> gp.storeData(TLV.of(0x66, new byte[0]).encode(), 0)).sw, 0x6A80);
                gp.renameISD(GPTestUtils.gpAID(SecurityDomainApplet.OPEN_AID));
            }
            try (var session = card.connect()) {
                assertEquals(session.transmit(AIDUtil.select(SecurityDomainApplet.OPEN_AID)).getSW(), 0x9000);
                assertEquals(session.transmit(AIDUtil.select(AIDUtil.create(ISSUER))).getSW(), 0x6A82);
            }
        }
    }

    @Test
    public void isolatedCards() throws Exception {
        var builder = new JavaCardEngine.Builder();
        var original = builder.build();
        var hidden = builder.withCardProfile(profile(false)).build();
        try (var a = original.connect(); var b = hidden.connect()) {
            assertEquals(HEX.formatHex(a.transceive(HEX.parseHex("80CA006600"))), "6A88");
            assertEquals(HEX.formatHex(b.transceive(HEX.parseHex("80CA9F7F00"))), "6A88");
            assertEquals(HEX.formatHex(a.transceive(HEX.parseHex("80CA9F7F00"))), "9F7F2A" + CardProfile.DEFAULT.cplc() + "9000");
            assertNotNull(GPTestUtils.openIsd(b).getRegistry());
        }
    }

    @Test
    public void ordinaryAppletKeepsItsOwnLimit() {
        var card = new JavaCardEngine.Builder().withCardProfile(profile(true)).build();
        var aid = AIDUtil.create("010203040506");
        card.installApplet(aid, HelloWorldApplet.class);
        try (var session = card.connect()) {
            assertEquals(session.transmit(AIDUtil.select(aid)).getSW(), 0x9000);
            assertEquals(session.transmit(new CommandAPDU(0, 2, 0, 0, new byte[129])).getSW(), 0x9000);
        }
    }

    @Test
    public void configuration() throws Exception {
        var file = Files.createTempFile("card-settings", ".properties");
        try {
            Files.writeString(file, "id=demo\nissuerAid=" + ISSUER + "\ncplc=" + CPLC
                    + "\natr=3B00\nmaxCommandData=128\nexposeCplc=false\nadvertiseGp231=true\n");
            assertEquals(CardProfile.load(file), profile(false));
            for (String bad : new String[]{"typo=true", "exposeCplc=yes", "issuerAid=11", "cplc=01",
                    "maxCommandData=256", "atr=0000", "issuerAid=A00000015143525300"}) {
                Files.writeString(file, "id=demo\n" + bad);
                expectThrows(IllegalArgumentException.class, () -> CardProfile.load(file));
            }
        } finally {
            Files.deleteIfExists(file);
        }
        expectThrows(IllegalArgumentException.class, () -> new JavaCardEngine.Builder()
                .withCardProfile(profile(true)).withSCP(new SCPConfig.SCP02()).build());
    }
}

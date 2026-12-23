// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package pro.javacard.engine;

import com.licel.jcardsim.utils.AIDUtil;
import javacard.framework.APDU;
import javacard.framework.Applet;
import org.globalplatform.GPSystem;
import org.globalplatform.contactless.GPCLSystem;
import org.testng.annotations.Test;
import pro.javacard.engine.globalplatform.GlobalPlatformProfile;
import pro.javacard.engine.globalplatform.SCPConfig;

import static org.testng.Assert.*;
import static pro.javacard.engine.globalplatform.GlobalPlatformProfile.*;

public class GlobalPlatformProfileTest {
    public static class Common extends Applet {
        public static void install(byte[] data, short offset, byte length) {
            new Common().register();
        }

        @Override
        public void process(APDU command) {
            GPSystem.getCardState();
        }
    }

    public static class Modern extends Applet {
        public static void install(byte[] data, short offset, byte length) {
            new Modern().register();
        }

        @Override
        public void process(APDU command) {
            GPSystem.getCardInfoLength((short) 0);
        }
    }

    public static class Contactless extends Applet {
        public static void install(byte[] data, short offset, byte length) {
            new Contactless().register();
        }

        @Override
        public void process(APDU command) {
            GPCLSystem.isCommunicationInterfaceEnabled((short) 0);
        }
    }

    public static class Broker extends Applet {
        public static void install(byte[] data, short offset, byte length) {
            new Broker().register();
        }

        @Override
        public void process(APDU command) {
        }

        public org.globalplatform.broker.BrokerListener listener;
    }

    @Test
    public void independentProfiles() {
        var aid = AIDUtil.create("010203040506");
        var defaults = JavaCardEngine.create();
        assertEquals(defaults.globalPlatformProfile(), CURRENT);
        expectThrows(IllegalArgumentException.class, () -> GlobalPlatformProfile.parse("2.4"));
        var builder = new JavaCardEngine.Builder().withSCP(new SCPConfig.SCP03(false));
        for (var version : JavaCardVersion.values()) {
            builder.withJavaCardVersion(version);
            var legacy = builder.withGlobalPlatformProfile(API_1_6).build();
            var modern = builder.withGlobalPlatformProfile(API_1_8).build();
            assertEquals(legacy.globalPlatformProfile(), API_1_6);
            assertEquals(modern.globalPlatformProfile(), API_1_8);
            assertEquals(legacy.javaCardVersion(), version);
            assertEquals(modern.javaCardVersion(), version);
            for (var fixture : java.util.List.of(Modern.class, Contactless.class)) {
                var missing = expectThrows(IllegalArgumentException.class, () -> legacy.installApplet(aid, fixture));
                assertTrue(missing.getMessage().contains("outside target API, GlobalPlatform api-1.6"), missing.getMessage());
                var stub = expectThrows(IllegalArgumentException.class, () -> modern.installExposedApplet(aid, fixture));
                assertTrue(stub.getMessage().contains("not implemented by this simulator, GlobalPlatform api-1.8"), stub.getMessage());
            }
            expectThrows(IllegalArgumentException.class, () -> legacy.loadApplet(AIDUtil.create("0102030405"), aid, Broker.class));
            legacy.installApplet(aid, Common.class);
            modern.installApplet(aid, Broker.class);
        }
        defaults.installApplet(aid, Modern.class);
    }
}

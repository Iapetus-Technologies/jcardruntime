// SPDX-FileCopyrightText: 2025 Martin Paljak <martin@martinpaljak.net>
// Modified by JCardRuntime contributors in 2026.
// SPDX-License-Identifier: Apache-2.0
package pro.javacard.engine;

import apdu4j.core.BIBO;
import apdu4j.pcsc.sim.SynthesizedCardTerminal;
import apdu4j.pcsc.sim.SynthesizedCardTerminals;
import apdu4j.prefs.Preference;
import apdu4j.prefs.PreferenceProvider;
import apdu4j.prefs.Preferences;
import com.licel.jcardsim.base.Simulator;
import javacard.framework.AID;
import javacard.framework.Applet;
import pro.javacard.engine.core.CallLog;
import pro.javacard.engine.faulty.FaultyConfig;
import pro.javacard.engine.globalplatform.CardProfile;
import pro.javacard.engine.globalplatform.GlobalPlatformEngine;
import pro.javacard.engine.globalplatform.GlobalPlatformProfile;
import pro.javacard.engine.globalplatform.SCPConfig;

import javax.smartcardio.TerminalFactory;
import java.time.Duration;
import java.util.Locale;
import java.util.function.Consumer;

// External programmer-facing interface: install/delete applets and open APDU (BIBO) sessions.
public interface JavaCardEngine {
    // Optional deterministic RNG seed. Absent (Parameter, not Default) means a real random card;
    // a value seeds every card RNG for reproducible key generation and signatures. GH #20.
    Preference.Parameter<Long> RNG_SEED = Preference.parameter("jcardruntime.rng.seed", Long.class, false);

    // Regex searched in each traced comment line; only matching lines are logged, unset is silent.
    Preference.Parameter<String> TRACE_FILTER = Preference.parameter("jcardruntime.trace.filter", String.class, false);

    Preference.Parameter<CallLog.Mode> CALLS = Preference.parameter("jcardruntime.calls", CallLog.Mode.class, false)
            .withConverter(mode -> CallLog.Mode.valueOf(mode.strip().toUpperCase(Locale.ROOT)));

    JavaCardVersion javaCardVersion();

    default int logicalChannels() {
        return 1;
    }

    default Preview preview() {
        return Preview.NONE;
    }

    GlobalPlatformProfile globalPlatformProfile();

    CardProfile cardProfile();

    AID installApplet(AID aid, Class<? extends Applet> appletClass, byte[] parameters);

    default AID installApplet(AID aid, Class<? extends Applet> appletClass) {
        return installApplet(aid, appletClass, new byte[0]);
    }

    AID installExposedApplet(AID aid, Class<? extends Applet> appletClass, byte[] parameters);

    default AID installExposedApplet(AID aid, Class<? extends Applet> appletClass) {
        return installExposedApplet(aid, appletClass, new byte[0]);
    }

    void deleteApplet(AID aid);

    void loadApplet(AID packageAid, AID appletAid, Class<? extends Applet> appletClass);

    Applet getApplet(AID aid);

    byte[] getATR();

    // Connect with default settings (no timeout, any protocol, no reset on close)
    default BIBO connect() {
        return connectFor(Duration.ZERO, "*", false);
    }

    default BIBO connect(String protocol) {
        return connectFor(Duration.ZERO, protocol, false);
    }

    default BIBO connect(String protocol, boolean resetOnClose) {
        return connectFor(Duration.ZERO, protocol, resetOnClose);
    }

    BIBO connectFor(Duration duration, String protocol, boolean resetOnClose);

    // pcsc-sim integration: factory mode backed by this engine
    default SynthesizedCardTerminal toTerminal() {
        return toTerminal("JCardRuntime.Terminal");
    }

    default SynthesizedCardTerminal toTerminal(String name) {
        return toTerminal(name, "T=1");
    }

    // A reader is either contact or contactless, so the card behind it answers on that interface
    // alone. Reaching a dual-interface card both ways takes a terminal for each.
    default SynthesizedCardTerminal toTerminal(String name, String protocol) {
        var terminal = new SynthesizedCardTerminal(name, protocol);
        // Factory mode: engine persists, fresh BIBO per connect, reset on close
        terminal.presentFactory(p -> connect(p, true), getATR());
        return terminal;
    }

    default TerminalFactory toTerminalFactory() {
        var terminals = new SynthesizedCardTerminals();
        terminals.addTerminal(toTerminal());
        return terminals.toFactory();
    }

    static JavaCardEngine create() {
        return new Builder().build();
    }

    final class Builder {
        private Simulator.ChannelCount channels = new Simulator.ChannelCount(1);
        private java.util.function.LongSupplier clock = System::nanoTime;

        private Integer apduBufferSize;
        private Integer t1InBlockSize;
        private Boolean coalesceT1Receives;

        /** Override the profile's shared APDU workspace (261..32767 bytes). */
        public Builder withApduBufferSize(int bytes) {
            apduBufferSize = bytes;
            return this;
        }

        /** T=1 incoming block size (1..254 bytes). Outgoing blocks are unchanged. */
        public Builder withT1InBlockSize(int bytes) {
            t1InBlockSize = bytes;
            return this;
        }

        /** Allow one extended T=1 receive call to collect several blocks, up to the available space. */
        public Builder withCoalescedT1Receives(boolean enabled) {
            coalesceT1Receives = enabled;
            return this;
        }

        public Builder withLogicalChannels(int count) {
            channels = new Simulator.ChannelCount(count);
            return this;
        }

        public Builder withNanoClock(java.util.function.LongSupplier source) {
            clock = java.util.Objects.requireNonNull(source);
            return this;
        }

        private Preview preview = Preview.NONE;

        public Builder withPreview(Preview selection) {
            preview = java.util.Objects.requireNonNull(selection);
            return this;
        }

        private JavaCardVersion version = JavaCardVersion.JC_3_0_5;
        private boolean simulatorMarker;
        private Consumer<CardEvent> observer;

        /** Called synchronously after each APDU. Observers must not call back into the card. */
        public Builder observeCommands(Consumer<CardEvent> observer) {
            this.observer = java.util.Objects.requireNonNull(observer);
            return this;
        }

        public Builder withJavaCardVersion(JavaCardVersion target) {
            version = java.util.Objects.requireNonNull(target);
            return this;
        }

        public Builder withSimulatorMarker(boolean enabled) {
            simulatorMarker = enabled;
            return this;
        }

        private ClassLoader classLoader = getClass().getClassLoader();
        private FaultyConfig faultConfig;
        private GlobalPlatformProfile profile = GlobalPlatformProfile.CURRENT;

        public Builder withGlobalPlatformProfile(GlobalPlatformProfile target) {
            profile = java.util.Objects.requireNonNull(target);
            return this;
        }

        private CardProfile cardProfile = CardProfile.DEFAULT;

        public Builder withCardProfile(CardProfile settings) {
            cardProfile = java.util.Objects.requireNonNull(settings);
            return this;
        }

        private SCPConfig scpConfig = SCPConfig.defaultConfig();
        private Preferences preferences = Preferences.from(PreferenceProvider.systemProperties());

        public Builder withClassLoader(ClassLoader cl) {
            this.classLoader = cl;
            return this;
        }

        public Builder preferences(Preferences prefs) {
            this.preferences = prefs;
            return this;
        }

        public Builder faulty(FaultyConfig config) {
            this.faultConfig = config;
            return this;
        }

        public Builder withSCP(SCPConfig config) {
            this.scpConfig = config;
            return this;
        }

        public JavaCardEngine build() {
            var effective = cardProfile.withApduSettings(
                    apduBufferSize == null ? cardProfile.apduBufferSize() : apduBufferSize,
                    t1InBlockSize == null ? cardProfile.t1InBlockSize() : t1InBlockSize,
                    coalesceT1Receives == null ? cardProfile.coalesceT1Receives() : coalesceT1Receives);
            var gp = new GlobalPlatformEngine(scpConfig, profile, effective);
            var sim = new Simulator(classLoader, gp, faultConfig, preferences, version, simulatorMarker, observer, preview, channels, clock);
            var scope = sim.asCurrent();
            try (scope) {
                // Constructors use JCSystem so we need the "current" reference
                gp.bootstrap();
            }
            sim.getTransientMemory().configure(effective);
            // Power on the freshly bootstrapped card: a reset-on-close session arms the power-up
            // that selects the default applet on the first command.
            sim.connect("*", true).close();
            return sim;
        }
    }
}

// SPDX-FileCopyrightText: 2025 Martin Paljak <martin@martinpaljak.net>
// Modified by JCardRuntime contributors in 2026.
// SPDX-License-Identifier: Apache-2.0
package pro.javacard.engine.tool;

import apdu4j.core.BIBO;
import apdu4j.core.BIBOSA;
import apdu4j.core.CardInfo;
import apdu4j.remote.AbstractTCPAdapter;
import apdu4j.remote.JCSDKClient;
import apdu4j.remote.JCSDKServer;
import apdu4j.remote.VSmartCardClient;
import com.licel.jcardsim.base.InstallSpec;
import javacard.framework.Applet;
import javacard.framework.SystemException;
import joptsimple.OptionException;
import joptsimple.OptionParser;
import joptsimple.OptionSet;
import joptsimple.OptionSpec;
import org.bouncycastle.util.encoders.Hex;
import org.jline.terminal.Terminal;
import org.jline.terminal.TerminalBuilder;
import org.jline.utils.NonBlockingReader;
import pro.javacard.capfile.CAPFile;
import pro.javacard.engine.JavaCardEngine;
import pro.javacard.engine.JavaCardVersion;
import pro.javacard.engine.Preview;
import pro.javacard.engine.globalplatform.CardProfile;
import pro.javacard.engine.globalplatform.GlobalPlatformProfile;
import pro.javacard.engine.globalplatform.SCPConfig;

import java.io.File;
import java.io.FileNotFoundException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

public class JCardTool {
    static OptionParser parser = new OptionParser();

    // Generic options
    static OptionSpec<Void> OPT_HELP = parser.acceptsAll(Arrays.asList("h", "help"), "Show this help").forHelp();
    static OptionSpec<Void> OPT_VERSION = parser.acceptsAll(Arrays.asList("V", "version"), "Show version");
    static OptionSpec<Void> OPT_CONTROL = parser.acceptsAll(Arrays.asList("c", "control"), "Start control interface");

    static OptionSpec<Integer> OPT_BUFFER = parser.accepts("apdu-buffer-size", "APDU workspace bytes (261-32767)")
            .withRequiredArg().ofType(Integer.class);
    static OptionSpec<Integer> OPT_T1_IN = parser.accepts("t1-in-block-size", "T=1 incoming block bytes (1-254)")
            .withRequiredArg().ofType(Integer.class);
    static OptionSpec<String> OPT_RECEIVE = parser.accepts("t1-receive", "Extended T=1 reads (segmented or coalesced)")
            .withRequiredArg();
    static OptionSpec<Integer> OPT_CHANNELS = parser.accepts("logical-channels", "Logical channels including basic (1-20)")
            .withRequiredArg().ofType(Integer.class).defaultsTo(1);
    static OptionSpec<String> OPT_EXPECT_PREVIEW = parser.accepts("expect-preview", "Required applet build preview")
            .withRequiredArg();
    static OptionSpec<String> OPT_PREVIEW = parser.accepts("enable-preview", "3.2 SDK preview (final or all)")
            .withRequiredArg().defaultsTo("none");
    static OptionSpec<String> OPT_TARGET = parser.accepts("jc-version", "Target API: 3.0.4, 3.0.5, 3.1, 3.2 (partial)")
            .withRequiredArg().defaultsTo("3.0.5");
    static OptionSpec<String> OPT_GP = parser.accepts("gp-profile", "GlobalPlatform API: current, api-1.6, api-1.8")
            .withRequiredArg().defaultsTo("current");
    static OptionSpec<String> OPT_CARD = parser.accepts("card-profile", "Card identity and management properties file")
            .withRequiredArg();
    static OptionSpec<String> OPT_SCP = parser.accepts("scp", "Development channel: scp03-s16, scp03-s8, scp02")
            .withRequiredArg().defaultsTo("scp03-s16");
    static OptionSpec<Void> OPT_CAPABILITIES = parser.accepts("capabilities", "Print the runtime capabilities record and exit");
    static OptionSpec<String> OPT_HASH = parser.accepts("expect-class-sha256", "Expected applet class digest").withRequiredArg();
    static OptionSpec<String> OPT_SOURCE = parser.accepts("source-file", "Check source name and timestamp").withRequiredArg();
    static OptionSpec<Void> OPT_EVENTS = parser.accepts("events", "Report card state and diagnostics after each APDU");
    static OptionSpec<Void> OPT_CHECK = parser.accepts("check", "Install locally and exit without opening a reader");
    static OptionSpec<Void> OPT_MARKER = parser.accepts("simulator-marker", "Enable the legacy jcardruntime applet field");
    static OptionSpec<Integer> OPT_IDLE = parser.accepts("idle-ms", "vsmartcard idle timeout in ms, 0 disables")
            .withRequiredArg().ofType(Integer.class).defaultsTo(0);

    // VSmartCard options
    static OptionSpec<Void> OPT_VSMARTCARD = parser.accepts("vsmartcard", "Run a VSmartCard client");
    static OptionSpec<Integer> OPT_VSMARTCARD_PORT = parser.accepts("vsmartcard-port", "VSmartCard port").withRequiredArg().ofType(Integer.class).defaultsTo(VSmartCardClient.DEFAULT_VSMARTCARD_PORT);
    static OptionSpec<String> OPT_VSMARTCARD_HOST = parser.accepts("vsmartcard-host", "VSmartCard host").withRequiredArg().ofType(String.class).defaultsTo(VSmartCardClient.DEFAULT_VSMARTCARD_HOST);
    static OptionSpec<String> OPT_VSMARTCARD_ATR = parser.accepts("vsmartcard-atr", "VSmartCard ATR").withRequiredArg().ofType(String.class);
    static OptionSpec<String> OPT_VSMARTCARD_PROTOCOL = parser.accepts("vsmartcard-protocol", "VSmartCard protocol").withRequiredArg().ofType(String.class).defaultsTo("*");

    // Oracle options
    static OptionSpec<Void> OPT_JCSDK = parser.accepts("jcsdk", "Run a JCSDK server");
    static OptionSpec<Integer> OPT_JCSDK_PORT = parser.accepts("jcsdk-port", "JCSDK port").withRequiredArg().ofType(Integer.class).defaultsTo(JCSDKServer.DEFAULT_JCSDK_PORT);
    static OptionSpec<String> OPT_JCSDK_HOST = parser.accepts("jcsdk-host", "JCSDK host").withRequiredArg().ofType(String.class).defaultsTo(JCSDKServer.DEFAULT_JCSDK_HOST);
    static OptionSpec<String> OPT_JCSDK_ATR = parser.accepts("jcsdk-atr", "JCSDK ATR").withRequiredArg().ofType(String.class);
    static OptionSpec<String> OPT_JCSDK_PROTOCOL = parser.accepts("jcsdk-protocol", "JCSDK protocol").withRequiredArg().ofType(String.class).defaultsTo("*");

    // Passthrough
    static OptionSpec<String> OPT_PASSTHROUGH_HOST = parser.accepts("passthrough-host", "JCSDK simulator host").withRequiredArg().ofType(String.class);
    static OptionSpec<Integer> OPT_PASSTHROUGH_PORT = parser.accepts("passthrough-port", "JCSDK simulator port").withRequiredArg().ofType(Integer.class).defaultsTo(JCSDKServer.DEFAULT_JCSDK_PORT);

    // .cap/.jar files to load
    static OptionSpec<File> toLoad = parser.nonOptions("path to .cap or .jar or classes directory").ofType(File.class);

    static OptionSpec<String> OPT_APPLET = parser.accepts("applet", "Applet class to install").withRequiredArg().ofType(String.class);
    static OptionSpec<String> OPT_PARAMS = parser.accepts("params", "Installation parameters").withRequiredArg().ofType(String.class);
    static OptionSpec<String> OPT_AID = parser.accepts("aid", "Applet AID").withRequiredArg().ofType(String.class);

    // Class loader for .jar/.cap/classes
    static final AppletClassLoader loader = new AppletClassLoader();


    // An adapter announces the card by what its session says, so an ATR asked for on the command
    // line is published on the sessions handed to the adapter. Without one, the adapter picks a
    // default the protocol in use can be negotiated from.
    static Function<String, BIBO> withATR(Function<String, BIBO> sim, OptionSet options, OptionSpec<String> spec, String fallback) {
        if (!options.has(spec) && fallback.isEmpty()) {
            return sim;
        }
        byte[] atr = Hex.decode(options.has(spec) ? options.valueOf(spec) : fallback);
        return protocol -> new BIBOSA(sim.apply(protocol), CardInfo.params(atr, protocol));
    }

    public static void main(String[] args) {
        String version = JCardTool.class.getPackage().getImplementationVersion();

        try {
            OptionSet options = parser.parse(args);

            var card = options.has(OPT_CARD) ? CardProfile.load(Path.of(options.valueOf(OPT_CARD))) : CardProfile.DEFAULT;
            boolean coalesce = options.has(OPT_RECEIVE) ? switch (options.valueOf(OPT_RECEIVE)) {
                case "segmented" -> false;
                case "coalesced" -> true;
                default -> throw new IllegalArgumentException("--t1-receive requires segmented or coalesced");
            } : card.coalesceT1Receives();
            card = card.withApduSettings(options.has(OPT_BUFFER) ? options.valueOf(OPT_BUFFER) : card.apduBufferSize(),
                    options.has(OPT_T1_IN) ? options.valueOf(OPT_T1_IN) : card.t1InBlockSize(), coalesce);
            String channel = options.valueOf(OPT_SCP);
            SCPConfig scp = switch (channel) {
                case "scp03-s16" -> new SCPConfig.SCP03(true);
                case "scp03-s8" -> new SCPConfig.SCP03(false);
                case "scp02" -> new SCPConfig.SCP02();
                default -> throw new IllegalArgumentException("Unknown secure channel " + channel);
            };
            var profile = GlobalPlatformProfile.parse(options.valueOf(OPT_GP));
            JavaCardVersion target = JavaCardVersion.parse(options.valueOf(OPT_TARGET));
            Preview preview = Preview.parse(options.valueOf(OPT_PREVIEW));
            preview.validate(target);
            if (options.has(OPT_EXPECT_PREVIEW) && Preview.parse(options.valueOf(OPT_EXPECT_PREVIEW)) != preview) {
                throw new IllegalArgumentException("Applet preview mismatch");
            }
            int channels = options.valueOf(OPT_CHANNELS);
            if (channels < 1 || channels > 20) {
                throw new IllegalArgumentException("Logical channels must be in 1..20");
            }
            Duration idle = Duration.ofMillis(options.valueOf(OPT_IDLE));
            if (idle.isNegative()) {
                throw new IllegalArgumentException("--idle-ms must be nonnegative");
            }
            if (options.has(OPT_CAPABILITIES)) {
                System.out.println("jcard.capabilities.v1 " + SessionEvents.runtime(version)
                        + " targets=3.0.4,3.0.5,3.1,3.2 gp=current,api-1.6,api-1.8 scp=scp03-s16,scp03-s8,scp02"
                        + " default=3.0.5 partial=true channels=1..20 preview=none,final,all pqc=ML-KEM-512,ML-KEM-768,ML-KEM-1024,ML-DSA-44,ML-DSA-65,ML-DSA-87"
                        + " apduBufferSize=261..32767 t1InBlockSize=1..254 t1Receive=segmented,coalesced"
                        + " dhkem=" + (Runtime.version().feature() >= 21 ? "P256,P384,P521,X25519,X448" : "none")
                        + " records=jcard.session.v1,jcard.event.v1");
                return;
            }
            if (options.has(OPT_VERSION)) {
                System.out.println("JCardRuntime v" + version + " Java Card target " + target + " GlobalPlatform " + profile + " card=" + card.id() + " scp=" + channel);
                System.out.println("Supported targets: 3.0.4, 3.0.5 (default), 3.1, 3.2. Partial implementation. Preview=" + preview);
                System.out.println("Partial rollback for instrumented applet writes. Sensitive results and integrity-sensitive arrays unavailable.");
                return;
            }

            if (options.has(OPT_HELP) || args.length == 0) {
                parser.printHelpOn(System.out);
                return;
            }

            boolean checkCard = options.has(OPT_CARD) && options.has(OPT_CHECK) && options.nonOptionArguments().isEmpty()
                    && !options.has(OPT_APPLET) && !options.has(OPT_AID) && !options.has(OPT_PARAMS);
            if (!checkCard && options.nonOptionArguments().isEmpty() && !options.has(OPT_PASSTHROUGH_HOST)) {
                System.err.println("Missing applets. Check --help");
                System.exit(2);
            }


            if (options.has(OPT_PASSTHROUGH_HOST) && (options.has(OPT_CHECK) || options.has(OPT_CHANNELS) || options.has(OPT_EXPECT_PREVIEW) || options.has(OPT_PREVIEW) || options.has(OPT_TARGET) || options.has(OPT_GP)
                    || options.has(OPT_CARD) || options.has(OPT_SCP)
                    || options.has(OPT_BUFFER) || options.has(OPT_T1_IN) || options.has(OPT_RECEIVE))) {
                throw new IllegalArgumentException("Card targets and --check require a local simulator");
            }
            ExecutorService exec = Executors.newFixedThreadPool(3);
            List<AbstractTCPAdapter> adapters = new ArrayList<>();

            if (options.has(OPT_PASSTHROUGH_HOST)) {
                JCSDKClient upstream = new JCSDKClient(options.valueOf(OPT_PASSTHROUGH_HOST), options.valueOf(OPT_PASSTHROUGH_PORT));
                AbstractTCPAdapter adapter = new VSmartCardClient(withATR(upstream, options, OPT_VSMARTCARD_ATR, ""));
                adapter = adapter.withHost(options.valueOf(OPT_VSMARTCARD_HOST));
                adapter = adapter.withPort(options.valueOf(OPT_VSMARTCARD_PORT));
                adapters.add(adapter);
            } else {
                Set<String> availableApplets = new TreeSet<>();
                Map<String, byte[]> defaultAID = new HashMap<>();

                System.err.printf("JCardRuntime v%s target=%s gp=%s card=%s scp=%s marker=%s preview=%s%n",
                        version, target, profile, card.id(), channel, options.has(OPT_MARKER), preview);
                var builder = new JavaCardEngine.Builder().withClassLoader(loader)
                        .withCardProfile(card).withSCP(scp).withLogicalChannels(channels)
                        .withGlobalPlatformProfile(profile).withJavaCardVersion(target).withPreview(preview).withSimulatorMarker(options.has(OPT_MARKER));
                if (options.has(OPT_EVENTS)) {
                    builder.observeCommands(event -> System.err.printf(
                            "jcard.event.v1 command=%d protocol=%s aid=%s sw=%04X depth=%d persistent=%d reset=%d deselect=%d exception=%s reason=%s source=%s%n",
                            event.command(), event.protocol(), event.selectedAid(), event.statusWord(), event.transactionDepth(),
                            event.persistentBytes(), event.resetBytes(), event.deselectBytes(), event.exceptionType(),
                            event.reason(), event.source()));
                }
                JavaCardEngine sim = builder.build();

                if (checkCard) {
                    System.out.printf("Card %s ready, issuer=%s maxCommandData=%d discovery=%s%n",
                            card.id(), card.issuerAid(), card.maxCommandData(), card.advertiseGp231() ? "2.3.1" : "off");
                    exec.shutdown();
                    return;
                }

                // Load non-options as applets & classes
                for (File f : options.valuesOf(toLoad)) {
                    Path p = f.toPath();
                    if (!options.has(OPT_EVENTS)) {
                        System.err.println("Applet source: " + p.toRealPath());
                    }
                    Path filename = p.getFileName();
                    if (filename == null) {
                        throw new FileNotFoundException("Not a file: " + p);
                    }

                    if (Files.isRegularFile(p) && filename.toString().endsWith(".cap")) {
                        CAPFile cap = CAPFile.fromFile(p);
                        for (Map.Entry<pro.javacard.capfile.AID, String> app : cap.getApplets().entrySet()) {
                            defaultAID.put(app.getValue(), app.getKey().getBytes());
                        }
                    }
                    availableApplets.addAll(loader.addApplet(p));
                }

                List<InstallSpec> spec = new ArrayList<>();

                if (availableApplets.isEmpty()) {
                    System.err.println("No applets found");
                    System.exit(1);
                } else if (options.has(OPT_APPLET)) {
                    Class<? extends Applet> applet = requireExtendsApplet(loader.loadClass(options.valueOf(OPT_APPLET)));
                    final byte[] aid;
                    if (!options.has(OPT_AID) && defaultAID.containsKey(options.valueOf(OPT_APPLET))) {
                        aid = defaultAID.get(options.valueOf(OPT_APPLET));
                    } else if (options.has(OPT_AID)) {
                        aid = Hex.decode(options.valueOf(OPT_AID));
                    } else {
                        throw new IllegalArgumentException("Missing --aid for " + applet.getName());
                    }
                    byte[] params = options.has(OPT_PARAMS) ? Hex.decode(options.valueOf(OPT_PARAMS)) : null;
                    spec.add(InstallSpec.of(aid, applet, params));
                } else if (availableApplets.size() == 1) {
                    String klass = availableApplets.iterator().next();
                    Class<? extends Applet> applet = requireExtendsApplet(loader.loadClass(klass));
                    final byte[] aid;
                    if (!options.has(OPT_AID) && defaultAID.containsKey(klass)) {
                        aid = defaultAID.get(klass);
                    } else if (options.has(OPT_AID)) {
                        aid = Hex.decode(options.valueOf(OPT_AID));
                    } else {
                        throw new IllegalArgumentException("Missing --aid for " + klass);
                    }
                    byte[] params = options.has(OPT_PARAMS) ? Hex.decode(options.valueOf(OPT_PARAMS)) : null;
                    spec.add(InstallSpec.of(aid, applet, params));
                } else {
                    System.err.println("Multiple applets found, use --applet");
                    for (String applet : availableApplets) {
                        System.err.println("- " + applet);
                    }
                    System.exit(1);
                }

                var events = new SessionEvents(options.has(OPT_EVENTS));
                if (options.has(OPT_EVENTS)) {
                    events.emit("start", SessionEvents.runtime(version) + " target=" + target + " preview=" + preview + " channels=" + channels + " gp=" + profile
                            + " card=" + card.id() + " scp=" + channel
                            + " apduBufferSize=" + card.apduBufferSize() + " t1InBlockSize=" + card.t1InBlockSize()
                            + " t1Receive=" + (coalesce ? "coalesced" : "segmented"));
                    Runtime.getRuntime().addShutdownHook(new Thread(events::stop));
                }
                for (InstallSpec s : spec) {
                    events.inspect(s, options.valueOf(OPT_HASH), options.valueOf(OPT_SOURCE));
                    sim.installApplet(s.getAID(), s.getAppletClass(), s.getParamters());
                    events.emit("installed", "aid=" + s.getAID());
                    System.err.printf("Installed class=%s aid=%s target=%s%n", s.getAppletClass().getName(), s.getAID(), target);
                }
                if (options.has(OPT_CHECK)) {
                    exec.shutdown();
                    return;
                }

                if (options.has(OPT_VSMARTCARD) || options.has(OPT_VSMARTCARD_PORT) || options.has(OPT_VSMARTCARD_HOST) || options.has(OPT_VSMARTCARD_PROTOCOL) || options.has(OPT_VSMARTCARD_ATR)) {
                    AbstractTCPAdapter adapter = new ReaderClient(withATR(protocol -> {
                        var session = sim.connectFor(idle, protocol, true);
                        System.err.println("vsmartcard session opened, protocol=" + protocol);
                        return events.reader(session, "vsmartcard", protocol);
                    }, options, OPT_VSMARTCARD_ATR, card.atr()));
                    adapter = adapter.withProtocol(options.valueOf(OPT_VSMARTCARD_PROTOCOL));
                    adapter = adapter.withHost(options.valueOf(OPT_VSMARTCARD_HOST));
                    adapter = adapter.withPort(options.valueOf(OPT_VSMARTCARD_PORT));
                    adapters.add(adapter);
                }

                if (options.has(OPT_JCSDK) || options.has(OPT_JCSDK_PORT) || options.has(OPT_JCSDK_HOST) || options.has(OPT_JCSDK_PROTOCOL) || options.has(OPT_JCSDK_ATR)) {
                    AbstractTCPAdapter adapter = new JCSDKServer(withATR(protocol -> events.reader(sim.connect(protocol, true), "jcsdk", protocol), options, OPT_JCSDK_ATR, card.atr()));
                    adapter = adapter.withProtocol(options.valueOf(OPT_JCSDK_PROTOCOL));
                    adapter = adapter.withHost(options.valueOf(OPT_JCSDK_HOST));
                    adapter = adapter.withPort(options.valueOf(OPT_JCSDK_PORT));
                    adapters.add(adapter);
                }
            }

            // Trap ctrl-c and similar signals
            Thread shutdownThread = new Thread(() -> {
                System.err.println("Ctrl-C, quitting JCardRuntime");
                exec.shutdownNow();
            });

            if (adapters.isEmpty()) {
                System.err.println("Use one of --vsmartcard or --jcsdk or --passthrough-host");
                System.exit(2);
            }

            Runtime.getRuntime().addShutdownHook(shutdownThread);
            if (options.has(OPT_CONTROL)) {
                adapters.forEach(exec::submit);
                boolean connected = true;
                // nativeSignals seems to be the trick to keep ctrl-c working with raw mode
                TerminalBuilder tb = TerminalBuilder.builder().nativeSignals(false).system(true).graphemeCluster(false);
                try (Terminal terminal = tb.build()) {
                    terminal.enterRawMode();
                    NonBlockingReader reader = terminal.reader();
                    while (!Thread.currentThread().isInterrupted()) {
                        int c = reader.read();
                        if (c == 27 || c == 113) {
                            // esc or q
                            System.err.println("Quit.");
                            break;
                        } else if (c == 116) {
                            // 't' tap/reset
                            System.err.println("Triggering a fresh tap: boop!");
                            adapters.forEach(AbstractTCPAdapter::tap);
                        } else if (c == 99) {
                            // 'c' for connection state
                            connected = !connected;
                            boolean finalConnected = connected;
                            System.err.println(String.format("%s the card", connected ? "Connecting" : "Disconnecting"));
                            adapters.forEach(a -> a.connected(finalConnected));
                        } else {
                            // print help
                            //System.err.println("Unknown key: " + c);
                            System.err.println("Press 't' to trigger tap, 'c' to toggle connection, 'q' or Esc to quit.");
                        }
                    }
                }
            } else {
                // This blocks until all are done, unless ctrl-c is hit
                exec.invokeAll(adapters);
            }

            Runtime.getRuntime().removeShutdownHook(shutdownThread);
            exec.shutdownNow();
            while (!exec.isTerminated()) {
                if (exec.awaitTermination(1, TimeUnit.MINUTES)) {
                    break;
                }
            }
            System.err.println("Thank you for using JCardRuntime v" + version + "!");
        } catch (LinkageError e) {
            System.err.println("Applet linkage failed for the installed simulator API: " + e.getMessage());
            System.exit(2);
        } catch (OptionException e) {
            System.err.println("Error: " + e.getMessage());
            System.exit(1);
        } catch (IllegalArgumentException e) {
            System.err.println(e.getClass().getSimpleName() + ": " + e.getMessage());
            System.exit(1);
        } catch (Exception e) {
            System.err.println(e.getClass().getSimpleName() + ": " + e.getMessage());
            System.exit(2);
        }
    }

    @SuppressWarnings("unchecked")
    private static Class<? extends Applet> requireExtendsApplet(Class<?> cls) {
        System.out.println("Validating " + cls.getName());
        if (!Applet.class.isAssignableFrom(cls)) {
            throw new SystemException(SystemException.ILLEGAL_VALUE);
        }
        return (Class<? extends Applet>) cls;
    }
}

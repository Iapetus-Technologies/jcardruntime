// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
import com.oracle.javacard.ams.AMServiceFactory;
import com.oracle.javacard.ams.script.APDUScript;
import javax.smartcardio.*;
import java.net.InetSocketAddress;
import java.nio.file.*;
import java.util.*;

public class OracleClient {
    public static void main(String[] args) throws Exception {
        var config = new Properties();
        try (var input = Files.newInputStream(Path.of(args[0]))) {
            config.load(input);
        }
        var service = AMServiceFactory.getInstance("GP2.2");
        service.setProperties(config);
        var address = new InetSocketAddress("127.0.0.1", Integer.parseInt(args[1]));
        var factory = TerminalFactory.getInstance("SocketCardTerminalFactoryType", List.of(address),
                "SocketCardTerminalProvider");
        var terminal = factory.terminals().list().get(0);
        if (!terminal.waitForCardPresent(5000)) throw new CardException("No reference card");
        var card = terminal.connect("*");
        try {
            var channel = card.getBasicChannel();
            String pkg = "aid:F001020304", app = pkg + "05";
            var deploy = service.openSession("aid:A000000151000000")
                    .load(pkg, com.oracle.javacard.ams.config.CAPFile.from(args[2]).getBytes()).install(pkg, app, app).close();
            new APDUScript().append(deploy).run(channel, command -> command, r -> r.getSW() != 0x9000);
            if (args[3].equals("pqc")) {
                new Pilot(command -> channel.transmit(new CommandAPDU(command)).getBytes(), args, 4).run();
                return;
            }
            var hex = HexFormat.of();
            for (int i = 3; i < args.length; i++) {
                var response = channel.transmit(new CommandAPDU(hex.parseHex(args[i])));
                System.out.println("result=" + hex.formatHex(response.getBytes()));
            }
        } finally {
            card.disconnect(true);
        }
    }
}

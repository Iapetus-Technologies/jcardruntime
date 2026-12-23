// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
import com.sun.jdi.Bootstrap;
import com.sun.jdi.event.BreakpointEvent;
import com.sun.jdi.event.ClassPrepareEvent;
import com.sun.jdi.request.EventRequest;

/** Attach to the local test CLI and pause only the thread executing the applet. */
public class BreakpointProbe {
    public static void main(String[] args) throws Exception {
        var connector = Bootstrap.virtualMachineManager().attachingConnectors().stream()
                .filter(c -> c.name().equals("com.sun.jdi.SocketAttach")).findFirst().orElseThrow();
        var options = connector.defaultArguments();
        options.get("hostname").setValue("127.0.0.1");
        options.get("port").setValue(args[0]);
        options.get("timeout").setValue("5000");
        var vm = connector.attach(options);
        try {
            var requests = vm.eventRequestManager();
            var prepared = requests.createClassPrepareRequest();
            prepared.addClassFilter("fixture.SessionProbe");
            prepared.enable();
            // The CLI starts suspended. Resume the initial VMStart event in the loop.
            while (true) {
                var events = vm.eventQueue().remove(15000);
                if (events == null) {
                    throw new AssertionError("No applet breakpoint before timeout");
                }
                try {
                    for (var event : events) {
                        if (event instanceof ClassPrepareEvent loaded) {
                            // The loader sees both the original class and the instrumented copy.
                            for (var location : loaded.referenceType().locationsOfLine(Integer.parseInt(args[1]))) {
                                var breakpoint = requests.createBreakpointRequest(location);
                                breakpoint.setSuspendPolicy(EventRequest.SUSPEND_EVENT_THREAD);
                                breakpoint.enable();
                            }
                        } else if (event instanceof BreakpointEvent hit) {
                            if (!hit.location().method().name().equals("process")) {
                                throw new AssertionError("Unexpected stop at " + hit.location());
                            }
                            requests.deleteAllBreakpoints();
                            System.out.println("Paused at " + hit.location());
                            Thread.sleep(Long.parseLong(args[2]));
                            return;
                        }
                    }
                } finally {
                    events.resume();
                }
            }
        } finally {
            vm.dispose();
        }
    }
}

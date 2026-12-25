import org.junit.platform.launcher.core.*;
import org.junit.platform.launcher.listeners.SummaryGeneratingListener;
import org.junit.platform.engine.discovery.DiscoverySelectors;

public class ScenicMapTestLauncher {
    public static void main(String[] args) {
        var listener = new SummaryGeneratingListener();
        var launcher = LauncherFactory.create();
        launcher.registerTestExecutionListeners(listener);
        launcher.execute(LauncherDiscoveryRequestBuilder.request().selectors(
            DiscoverySelectors.selectClass("cn.iocoder.yudao.module.ticket.service.TicketScenicMapTest"),
            DiscoverySelectors.selectClass("cn.iocoder.yudao.module.ticket.service.TicketOrderCompletionTest"),
            DiscoverySelectors.selectClass("cn.iocoder.yudao.module.ticket.service.TicketOrderServiceTest")
        ).build());
        var out = new java.io.PrintWriter(System.out, true);
        listener.getSummary().printTo(out);
        listener.getSummary().printFailuresTo(out);
        if (listener.getSummary().getTestsSucceededCount() != 36 || listener.getSummary().getTestsFailedCount() != 0) System.exit(1);
    }
}

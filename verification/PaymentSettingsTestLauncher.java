import org.junit.platform.launcher.core.*;
import org.junit.platform.launcher.listeners.SummaryGeneratingListener;
import org.junit.platform.engine.discovery.DiscoverySelectors;
public class PaymentSettingsTestLauncher {
    public static void main(String[] args) {
        var listener=new SummaryGeneratingListener();var launcher=LauncherFactory.create();launcher.registerTestExecutionListeners(listener);
        launcher.execute(LauncherDiscoveryRequestBuilder.request().selectors(DiscoverySelectors.selectClass("cn.iocoder.yudao.module.ticket.service.TicketPaymentSettingsServiceTest")).build());
        var out=new java.io.PrintWriter(System.out,true);listener.getSummary().printTo(out);listener.getSummary().printFailuresTo(out);
        if(listener.getSummary().getTestsFailedCount()!=0 || listener.getSummary().getTestsSucceededCount()!=18)System.exit(1);
    }
}

import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder;
import org.junit.platform.launcher.core.LauncherFactory;
import org.junit.platform.launcher.listeners.SummaryGeneratingListener;
import org.junit.platform.engine.discovery.DiscoverySelectors;
import java.io.PrintWriter;

public class TestLauncher {
    public static void main(String[] args) {
        var builder=LauncherDiscoveryRequestBuilder.request().selectors(
                DiscoverySelectors.selectClass("cn.iocoder.yudao.module.ticket.service.TicketWechatCredentialServiceTest"),
                DiscoverySelectors.selectClass("cn.iocoder.yudao.module.ticket.service.TicketImageUrlTest"),
                DiscoverySelectors.selectClass("cn.iocoder.yudao.module.ticket.service.TicketOrderServiceTest"),
                DiscoverySelectors.selectClass("cn.iocoder.yudao.module.ticket.service.TicketPaymentBindingTest"));
        if(java.util.Arrays.asList(args).contains("--upstream")) builder.selectors(
                DiscoverySelectors.selectClass("cn.iocoder.yudao.module.ticket.service.PayExpirySafetyTest"));
        var request=builder.build();
        var listener=new SummaryGeneratingListener();
        var launcher=LauncherFactory.create();
        launcher.registerTestExecutionListeners(listener);
        launcher.execute(request);
        var writer=new PrintWriter(System.out,true);
        listener.getSummary().printTo(writer);
        listener.getSummary().printFailuresTo(writer);
        if(listener.getSummary().getTestsFailedCount()>0 || listener.getSummary().getTestsSucceededCount()==0) System.exit(1);
    }
}

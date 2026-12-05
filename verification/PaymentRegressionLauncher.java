import org.junit.platform.launcher.core.*;
import org.junit.platform.launcher.listeners.SummaryGeneratingListener;
import org.junit.platform.engine.discovery.DiscoverySelectors;
public class PaymentRegressionLauncher {
    public static void main(String[] args) {
        var listener=new SummaryGeneratingListener();var launcher=LauncherFactory.create();launcher.registerTestExecutionListeners(listener);
        var request=LauncherDiscoveryRequestBuilder.request();
        for(String name:new String[]{"TicketPaymentBindingTest","TicketOrderServiceTest","TicketOrderCompletionTest","TicketRefundServiceTest","PayExpirySafetyTest"})request.selectors(DiscoverySelectors.selectClass("cn.iocoder.yudao.module.ticket.service."+name));
        launcher.execute(request.build());var out=new java.io.PrintWriter(System.out,true);listener.getSummary().printTo(out);listener.getSummary().printFailuresTo(out);
        if(listener.getSummary().getTestsFailedCount()!=0 || listener.getSummary().getTestsSucceededCount()==0)System.exit(1);
    }
}

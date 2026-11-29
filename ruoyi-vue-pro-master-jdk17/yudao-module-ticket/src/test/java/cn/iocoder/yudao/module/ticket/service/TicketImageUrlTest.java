package cn.iocoder.yudao.module.ticket.service;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class TicketImageUrlTest {
    @Test void localFileEndpointsAndProductionHttpsAreAcceptedByBeanValidation() {
        try(var factory=Validation.buildDefaultValidatorFactory()) {
            var validator=factory.getValidator();
            for(String url:new String[]{"","https://cdn.example.org/cover.png","http://127.0.0.1:48080/admin-api/infra/file/4/get/20261128/a%20b.png","http://localhost:48080/admin-api/infra/file/4/get/a.png"}) {
                var request=new TicketRequests.Channel(null,"test","wx1111111111111111",null,null,url,"#963F37",false);
                assertTrue(validator.validate(request).isEmpty(),url);
            }
        }
    }
    @Test void unsafeAndArbitraryHttpAddressesAreRejected() {
        for(String url:new String[]{"javascript:alert(1)","data:image/png;base64,test","http://example.org/a.png","http://127.0.0.1.evil.org/admin-api/infra/file/4/get/a.png","http://127.0.0.1:48080/private/a.png","https://cdn.example.org/a b.png"}) assertFalse(url.matches(TicketRequests.IMAGE_URL),url);
    }
}

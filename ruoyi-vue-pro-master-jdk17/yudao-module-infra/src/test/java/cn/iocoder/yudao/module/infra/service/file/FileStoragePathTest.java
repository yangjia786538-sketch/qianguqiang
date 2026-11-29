package cn.iocoder.yudao.module.infra.service.file;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class FileStoragePathTest {
    @Test void specialNamesProduceUniqueSafeStoragePaths() {
        var service=new FileServiceImpl();
        String a=service.generateStoragePath("封面 空格+百分号%.PNG","ticket"), b=service.generateStoragePath("封面 空格+百分号%.PNG","ticket");
        assertNotEquals(a,b); assertTrue(a.matches("ticket/[0-9/]+[a-f0-9]{32}\\.png"),a);
        assertFalse(a.contains("%"));assertFalse(a.contains("+"));assertFalse(a.contains(" "));
    }
    @Test void originalPathValidationCannotBeBypassedByRandomNames() {
        var service=new FileServiceImpl();
        assertThrows(RuntimeException.class,()->service.generateStoragePath("../secret.png","ticket"));
        assertThrows(RuntimeException.class,()->service.generateStoragePath("ok.png","../private"));
    }
}

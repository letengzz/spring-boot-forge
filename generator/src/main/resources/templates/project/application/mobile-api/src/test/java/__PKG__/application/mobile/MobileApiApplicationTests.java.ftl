package [=basePackage].application.mobile;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = "forge.security.enabled=false")
class MobileApiApplicationTests {

    @Test
    void contextLoads() {
    }
}

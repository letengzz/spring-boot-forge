package [=basePackage].application.admin;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = "forge.security.enabled=false")
class AdminWebApplicationTests {

    @Test
    void contextLoads() {
    }
}

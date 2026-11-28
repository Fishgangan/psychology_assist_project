package com.driedfish.project_psychology_health_assist;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

// 这个测试会启动完整 Spring 上下文（连 MySQL / Redis / 向量库），
// 只适合本地手动跑，默认禁用，避免 clone 下来 mvn test 直接红。
@Disabled("需要 MySQL / Redis / embedding key，本地手动运行")
@SpringBootTest
class ProjectPsychologyHealthAssistApplicationTests {

    @Test
    void contextLoads() {
    }

}

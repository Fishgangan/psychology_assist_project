package com.driedfish.project_psychology_health_assist.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.concurrent.CompletableFuture;

// 启动预热：首字节延迟里有 300~900ms 是连接/TLS/模型冷启动，
// 提前空跑一次能让首个真实请求直接命中热连接。
// 异步执行，不阻塞应用就绪；失败只记日志，不影响可用性。
@Slf4j
@Component
public class StartupWarmupRunner implements ApplicationRunner {

    private final ChatClient turnScreenClient;
    private final ChatClient chatClient;

    public StartupWarmupRunner(@Qualifier("turnScreen") ChatClient turnScreenClient,
                               @Qualifier("chat") ChatClient chatClient) {
        this.turnScreenClient = turnScreenClient;
        this.chatClient = chatClient;
    }

    @Override
    public void run(ApplicationArguments args) {
        // 启动线程上只提交任务，不等结果——预热失败不能让应用起不来
        // 两次调用并行：串行要 5s，窗口内进来的真实请求会和预热抢连接
        CompletableFuture<Void> screenTask =
                CompletableFuture.runAsync(() -> timeIt("screen", turnScreenClient));
        CompletableFuture<Void> chatTask =
                CompletableFuture.runAsync(() -> timeIt("chat", chatClient));
        CompletableFuture.allOf(screenTask, chatTask)
                .whenComplete((ignored, error) ->
                        log.info("预热结束（失败为 -1 见上方告警）"));
    }

    private void timeIt(String name, ChatClient client) {
        long t0 = System.currentTimeMillis();
        try {
            client.prompt().user("你好").call().content();
            log.info("预热[{}]完成：{}ms", name, System.currentTimeMillis() - t0);
        } catch (Exception e) {
            log.warn("预热失败（不影响启动）：{}", name, e);
        }
    }
}

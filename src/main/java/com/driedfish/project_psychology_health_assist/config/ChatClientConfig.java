package com.driedfish.project_psychology_health_assist.config;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
public class ChatClientConfig {

    //心理对话
    //默认选项在这里声明，服务层就不必每次重建 options：
    //- model 仍以 yml 为准（spring.ai.open-ai.chat.options.model）
    //- streamUsage 让流式响应的最后一块带上 token 用量，用于记录成本
    @Bean("chat")
    public ChatClient chatClient(ChatClient.Builder builder,
                                 @Value("${spring.ai.open-ai.chat.options.model:qwen4-max}") String chatModel) {
        return builder
                //.defaultAdvisors(new SimpleLoggerAdvisor(10))   // order=10 > RAG 的 0,调试用，注释掉后正常运行
                .defaultOptions(OpenAiChatOptions.builder()
                        .model(chatModel)
                        .streamUsage(true)
                        .build())
                .build();
    }
    //情绪标签
    @Bean("emotionTag")
    public ChatClient emotionChatClient(ChatClient.Builder builder,
                                        @Value("${spring.ai.open-ai.emotion.model:qwen3.8-flash}") String emotionAiModel) {
        return builder
                .defaultOptions(ChatOptions.builder().model(emotionAiModel).build())
                .build();
    }
    //情绪分析（json）
    @Bean("emotionComplete")
    public ChatClient emotionCompleteChatClient(ChatClient.Builder builder,
                                                @Value("${spring.ai.open-ai.emotionComplete.model:qwen3.8-flash}") String emotionCompleteAiModel) {
        return builder
                .defaultOptions(ChatOptions.builder().model(emotionCompleteAiModel).build())
                .build();
    }
    //记忆总结
    @Bean("memoryCompact")
    public ChatClient memoryCompactChatClient(ChatClient.Builder builder,
                                                @Value("${spring.ai.open-ai.memoryCompact.model:qwen3.8-flash}") String memoryCompactAiModel) {
        return builder
                .defaultOptions(ChatOptions.builder().model(memoryCompactAiModel).build())
                .build();
    }
    //回合前置判定（风险 + 是否检索）
    //独立 client：判定只是分类任务，换成出字更快的 Qwen2.5-14B（硅基流动）
    //三个地址类配置都读 spring.ai.open-ai.turnScreen.*，没配就回落到默认值
    @Bean("turnScreen")
    public ChatClient turnScreenChatClient(RestClient.Builder restClientBuilder,
                                           @Value("${spring.ai.open-ai.turnScreen.base-url:https://api.siliconflow.cn}") String baseUrl,
                                           @Value("${spring.ai.open-ai.turnScreen.api-key:${SILICONFLOW_API_KEY}}") String apiKey,
                                           @Value("${spring.ai.open-ai.turnScreen.completions-path:/v1/chat/completions}") String completionsPath,
                                           @Value("${spring.ai.open-ai.turnScreen.model:Qwen/Qwen2.5-14B-Instruct}") String turnScreenAiModel) {
        OpenAiApi openAiApi = OpenAiApi.builder()
                .baseUrl(baseUrl)
                .apiKey(apiKey)
                // base-url 不带 /v1 时用默认 /v1/chat/completions；带 /v1 时在 yml 里覆盖成 /chat/completions
                .completionsPath(completionsPath)
                // 1.0.3 里 RestClient.Builder 挂在 OpenAiApi 上，不在 OpenAiChatModel 上
                .restClientBuilder(restClientBuilder)
                .build();
        OpenAiChatModel chatModel = OpenAiChatModel.builder()
                .openAiApi(openAiApi)
                // 手动 new 的 model 不会自动带上观测注册表，不显式给 NOOP 会在调用时 NPE
                .observationRegistry(ObservationRegistry.NOOP)
                .defaultOptions(OpenAiChatOptions.builder()
                        .model(turnScreenAiModel)
                        // 判定要稳定，不要发挥
                        .temperature(0.0)
                        .build())
                .build();
        return ChatClient.builder(chatModel).build();
    }
}

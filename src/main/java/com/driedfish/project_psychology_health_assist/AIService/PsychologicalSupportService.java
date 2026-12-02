package com.driedfish.project_psychology_health_assist.AIService;
import com.driedfish.project_psychology_health_assist.AIService.memory.ConversationMemoryService;
import com.driedfish.project_psychology_health_assist.common.DTO.command.ConsultationSessionCreateDTO;
import com.driedfish.project_psychology_health_assist.common.DTO.response.ConsultationMessageResponseDTO;
import com.driedfish.project_psychology_health_assist.common.ResultCode;
import com.driedfish.project_psychology_health_assist.common.entity.ConsultationMessage;
import com.driedfish.project_psychology_health_assist.common.entity.ConsultationSession;
import com.driedfish.project_psychology_health_assist.common.exception.BusinessException;
import com.driedfish.project_psychology_health_assist.rag.RagContextService;
import com.driedfish.project_psychology_health_assist.rag.RagIntentStore;
import com.driedfish.project_psychology_health_assist.service.ConsultationMessageService;
import com.driedfish.project_psychology_health_assist.service.ConsultationSessionService;
import com.driedfish.project_psychology_health_assist.service.EmotionAnalysisService;
import com.driedfish.project_psychology_health_assist.AIService.TurnScreenService.ScreenContext;
import com.driedfish.project_psychology_health_assist.AIService.TurnScreenService.TurnScreen;
import com.driedfish.project_psychology_health_assist.util.SessionUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.SignalType;
import reactor.core.scheduler.Schedulers;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.ThreadLocalRandom;




@Slf4j
@Service
public class PsychologicalSupportService {
    // 乱码彩蛋：命中乱码时，有 10% 概率返回 index 0 的彩蛋话术
    private static final int CAT_EGG_RATE = 10;

    @Value("${spring.ai.open-ai.chat.options.model:qwen3.8-27b}")
    private String currentAiModel;
    private int lastCatIndex = -1;
    private final ChatClient chatClient;
    private final RagContextService ragContextService;
    private final RagIntentStore ragIntentStore;
    private final ConsultationSessionService consultationSessionService;
    private final ConsultationMessageService consultationMessageService;
    private final EmotionAnalysisService emotionAnalysisService;
    private final ConversationMemoryService conversationMemoryService;
    private final TurnScreenService turnScreenService;
    public PsychologicalSupportService(
            @Qualifier("chat") ChatClient chatClient,
            RagContextService ragContextService,
            RagIntentStore ragIntentStore,
            ConsultationSessionService consultationSessionService,
            ConsultationMessageService consultationMessageService,
            EmotionAnalysisService emotionAnalysisService,
            ConversationMemoryService conversationMemoryService,
            TurnScreenService turnScreenService
               ){

        this.chatClient=chatClient;
        this.ragContextService=ragContextService;
        this.ragIntentStore=ragIntentStore;
        this.consultationSessionService=consultationSessionService;
        this.consultationMessageService=consultationMessageService;
        this.emotionAnalysisService=emotionAnalysisService;
        this.conversationMemoryService=conversationMemoryService;
        this.turnScreenService=turnScreenService;

    }
    //对话准备记录：一轮对话开始前装配好的全部上下文
    //startedAt：请求进入时的时间戳，用于统计首字延迟（排查用，稳定后可移除）
    //userMessage：真正参与本轮的那句（重新生成时是库里的原文，不是请求体）
    private record ChatPreparation(Long userMessageId, List<Message> messages, TurnScreen screen,
                                   long startedAt, String userMessage) {}

    //开始会话
    public StructOutPut.StreamChatSession startSession(Long userId, ConsultationSessionCreateDTO createDTO) {
        // 会话创建逻辑
        ConsultationSession consultationSession = consultationSessionService.createSession(userId, createDTO);
        //将初始用户消息保存到Message表
        consultationMessageService.saveUserMessage(consultationSession.getId(), createDTO.getInitialMessage());
        //创建会话信息
        String sessionId="session_"+consultationSession.getId();
        return new StructOutPut.StreamChatSession(
                sessionId,
                userId,
                createDTO.getSessionTitle(),
                createDTO.getInitialMessage(),
                System.currentTimeMillis(),
                System.currentTimeMillis()+86400000L,//会话过期时间24h
                1L,
                "ACTIVE"

        );


    }
    //流式对话
    public Flux<String> streamPsychologicalChat(String sessionId,String userMessage,Long userId,boolean regenerate) {

        Long dbSessionId = SessionUtils.extractSessionId(sessionId);
        String conversationId = SessionUtils.conversationId(sessionId);

        //用Mono.fromCallable创建响应流 把SQL操作放到Callable中，防止阻塞主线程，导致响应延迟
        return Mono.fromCallable(()->{
            long startedAt = System.currentTimeMillis();
            //检查会话是否属于当前用户
            consultationSessionService.checkSessionOwner(dbSessionId,userId);
            Long userMessageId = null;
            // 非重新生成时用请求体的文本；重新生成时用库里那句（请求体可能被改过，不可信）
            String effectiveUserMessage = userMessage;
            if (regenerate) {
                ConsultationMessage lastUser = rollbackLastTurn(dbSessionId, conversationId, userMessage);
                userMessageId = lastUser.getId();
                effectiveUserMessage = lastUser.getContent();
            } else {
                //是否是初始消息
                boolean isInitialMessage=false;
                //检查会话是否存在，避免重复保存
                Integer messageCount = consultationMessageService.getMessageCountBySessionId(dbSessionId);
                if(messageCount==1){
                    ConsultationMessageResponseDTO lastMessage = consultationMessageService.getLastMessageBySessionId(dbSessionId);
                    if(lastMessage!=null&&lastMessage.getSenderType()==1&&userMessage.equals(lastMessage.getContent())){
                        isInitialMessage=true;
                        userMessageId = lastMessage.getId();
                    }
                }
                if(!isInitialMessage){
                    //保存用户消息到Message表
                    userMessageId = consultationMessageService.saveUserMessage(dbSessionId, userMessage).getId();
                }
            }
            //准备对话记录,判断前置意图（耗时统计在方法内打印）
            return prepareChatPreparation(conversationId, dbSessionId, userMessageId, effectiveUserMessage, startedAt);
        })
            .subscribeOn(Schedulers.boundedElastic())
                //用flatMapMany创建响应流
                .flatMapMany(chatPreparation ->{
                    StringBuilder aiResponse=new StringBuilder();
                    AtomicInteger tokenCount = new AtomicInteger();
                    // 流式响应默认不带 usage，最后一块才带；存下来给末尾日志用
                    AtomicReference<Usage> usageRef = new AtomicReference<>();
                    // 乱码不走模型：直接用固定话术，省一次主模型调用和检索
                    Flux<String> tokens = chatPreparation.screen().isCat()
                            ? Flux.just(pickCatReply())
                            : chatClient.prompt()
                                    .messages(chatPreparation.messages())
                                    .options(OpenAiChatOptions.builder()
                                            .model(currentAiModel)
                                            // 让服务端在最后一块里带上 token 用量
                                            .streamUsage(true)
                                            .build())
                                    .stream()
                                    .chatResponse()
                                    .doOnNext(response -> {
                                        // 用量只在最后一块出现，拿到就存
                                        if (response.getMetadata() != null
                                                && response.getMetadata().getUsage() != null
                                                && response.getMetadata().getUsage().getTotalTokens() > 0) {
                                            usageRef.set(response.getMetadata().getUsage());
                                        }
                                    })
                                    // 只有带内容的分片才是一段正文；最后一块通常只有 usage（无正文，不能返回 null）
                                    .mapNotNull(response -> response.getResult() == null
                                            ? null : response.getResult().getOutput().getText())
                                    .filter(StringUtils::hasText);
                    // 两条路径共用同一套后处理，否则彩蛋那条不会落库、历史里会缺一句
                    return tokens
                            // 处理流式响应
                                .doOnNext(fragment -> {
                                    aiResponse.append(fragment);
                                    // 断连验证用：第 1 个和每 20 个 token 打一条，看断开后是否还在到达
                                    int count = tokenCount.incrementAndGet();
                                    if (count == 1) {
                                        log.info("首字延迟 {}ms, sessionId={}",
                                                System.currentTimeMillis() - chatPreparation.startedAt(), sessionId);
                                    }
                                    if (count == 1 || count % 20 == 0) {
                                        log.info("token 到达 #{}, 已累计 {} 字, sessionId={}",
                                                count, aiResponse.length(), sessionId);
                                    }
                                })
                                // 断连验证用：真被取消时会走到这里
                                .doOnCancel(() -> log.info("上游收到 cancel：sessionId={}", sessionId))
                                .doOnComplete(()->{
                                    String completeRes=aiResponse.toString();
                                    Usage usage = usageRef.get();
                                    if (usage != null) {
                                        log.info("主对话用量：prompt={} completion={} total={} sessionId={}",
                                                usage.getPromptTokens(), usage.getCompletionTokens(),
                                                usage.getTotalTokens(), sessionId);
                                    }
                                        //记录本轮 AI 回复（流结束后调用）
                                        //用Mono.fromRunnable创建响应流 把SQL操作放到Runnable中，防止阻塞主线程，导致响应延迟
                                        Mono.fromRunnable(()->{
                                            if(StringUtils.hasText(completeRes)){
                                                conversationMemoryService.record(conversationId, completeRes);
                                                consultationMessageService.saveAiMessage(dbSessionId, completeRes, currentAiModel);}
                                            //分析用户情绪：只有涉及自身状态时才做，纯知识问答跳过
                                            if (chatPreparation.screen().selfRelated()) {
                                                String emotionTag = emotionAnalysisService.updateMessageEmotionTag(
                                                        chatPreparation.userMessageId(), chatPreparation.userMessage());
                                                //更新会话情绪分析(json)
                                                emotionAnalysisService.updateSessionEmotionAnalysis(dbSessionId,emotionTag);
                                            }
                                            conversationMemoryService.compactIfNeeded(conversationId, dbSessionId);


                                        }
                                        ).subscribeOn(Schedulers.boundedElastic())
                                                .doOnError(error->{
                                                    log.error("保存AI助手消息到Message表失败",error);
                                                })
                                                .subscribe();

                                        }
                                        )


                                .doOnError(error->{
                                        log.error("AI助手调用失败",error);
                                })
                            // 终止信号：CANCEL=客户端断开，ON_ERROR=链路出错，ON_COMPLETE=正常结束
                            .doFinally(signalType->{
                                log.info("流终止：signal={} 已生成 {} 字, sessionId={}",
                                        signalType, aiResponse.length(), sessionId);
                            });
                }  );


    }

    //删除会话
    @Transactional(rollbackFor = Exception.class)
    public void deleteSession(String sessionId,Long userId) {
        Long dbSessionId = SessionUtils.extractSessionId(sessionId);
        //检查会话是否属于当前用户
        consultationSessionService.checkSessionOwner(dbSessionId,userId);
        consultationMessageService.deleteMessagesBySessionId(dbSessionId);
        consultationSessionService.deleteSession(dbSessionId);
        conversationMemoryService.clear(SessionUtils.conversationId(sessionId));
    }

    // ========================== 以下为私有方法 ==========================

    // 重新生成：撤销上一轮——删掉上一条 AI 回复、弹掉记忆尾部一轮。
    // 返回库里那条用户消息：id 复用它（不重复插），内容也以它为准——
    // 客户端可能在 body 里塞一句不同的话，服务端只能认数据库里已经落库的那句
    private ConsultationMessage rollbackLastTurn(Long dbSessionId, String conversationId, String requestMessage) {
        ConsultationMessage lastAi = consultationMessageService.getLastAiMessage(dbSessionId);
        if (lastAi == null) {
            throw new BusinessException(ResultCode.NO_AI_MESSAGE_TO_REGENERATE);
        }
        // 已压进摘要的轮次无法撤销：摘要里那句话删不掉，重新生成后新旧两句都会留在长期记忆里
        ConsultationSession session = consultationSessionService.getSessionById(dbSessionId);
        LocalDateTime summarizedAt = session == null ? null : session.getMemorySummaryUpdatedAt();
        if (summarizedAt != null && lastAi.getCreatedAt() != null
                && !lastAi.getCreatedAt().isAfter(summarizedAt)) {
            throw new BusinessException(ResultCode.REGENERATE_NOT_ALLOWED);
        }
        consultationMessageService.deleteById(lastAi.getId());
        conversationMemoryService.removeLastTurn(conversationId);
        ConsultationMessage lastUser = consultationMessageService.getLastUserMessage(dbSessionId);
        if (lastUser == null) {
            throw new BusinessException(ResultCode.NO_AI_MESSAGE_TO_REGENERATE);
        }
        if (!lastUser.getContent().equals(requestMessage)) {
            log.warn("重新生成时请求体文本与库中不一致，以库为准：sessionId={}", dbSessionId);
        }
        return lastUser;
    }

    //聊天前置意图准备（startedAt 只用于统计耗时，排查完可移除）
    private ChatPreparation prepareChatPreparation(String conversationId, Long dbSessionId,Long userMessageId,
                                                   String userMessage, long startedAt) {
        long tMemoryStart = System.currentTimeMillis();
        List<Message> messages;
        ScreenContext context;
        try {
            // 先装配记忆：前置判定需要上一轮对话，判断本轮是否依赖上文
            messages = conversationMemoryService.prepare(conversationId, dbSessionId, userMessage);
            context = new ScreenContext(
                    lastUserUtterance(messages), lastAiTail(messages, 120), ragIntentStore.get(conversationId));
        } catch (Exception e) {
            // 记忆装配失败也要能继续对话：退化成"系统提示 + 当前这句"，不丢用户的求助
            log.warn("装配记忆失败，退化为无记忆继续：sessionId={}", dbSessionId, e);
            messages = new ArrayList<>();
            messages.add(new SystemMessage(PromptManage.PSYCHOLOGICAL_SUPPORT_SYSTEM_PROMPT));
            messages.add(new UserMessage(userMessage));
            context = ScreenContext.empty();
        }
        long tScreenStart = System.currentTimeMillis();
        TurnScreen screen = turnScreenService.screen(userMessage, context);
        long tRagStart = System.currentTimeMillis();
        // 依赖上文的追问也检索：用户问"那怎么办"时最需要具体办法
        boolean needRetrieval = screen.needKnowledge() || screen.needContext();
        String knowledge = null;
        if (needRetrieval) {
            knowledge = ragContextService.buildContext(userMessage, screen.searchQuery());
            // 覆盖写入：换话题时模型给的是全新检索词，旧的自然被顶掉
            ragIntentStore.save(conversationId, screen.searchQuery());
        }
        long tRagEnd = System.currentTimeMillis();
        // 按"谁有风险"分流话术：本人→危机干预，他人→同伴求助，新闻/引用→不追加
        String directive = crisisDirective(screen);
        if (directive != null) {
            messages = appendDirective(messages, directive);
        }
        if (StringUtils.hasText(knowledge)) {
            messages = appendKnowledge(messages, knowledge);
        }
        // 排查埋点：首字延迟里"准备阶段"到底花在哪
        log.info("准备耗时：db={}ms memory={}ms screen={}ms rag={}ms total={}ms sessionId={}",
                tMemoryStart - startedAt, tScreenStart - tMemoryStart,
                tRagStart - tScreenStart, tRagEnd - tRagStart,
                tRagEnd - startedAt, dbSessionId);
        // 排查埋点：prompt 体积（字符数不是 token 数，但能看出历史/RAG 各占多少）
        int historyChars = 0;
        for (Message message : messages) {
            historyChars += message.getText() == null ? 0 : message.getText().length();
        }
        log.info("prompt 体积：消息数={} 总字符={} sessionId={}", messages.size(), historyChars, dbSessionId);
        return new ChatPreparation(userMessageId, messages, screen, startedAt, userMessage);
    }

    // 上一条用户消息（不含当前这句），用于判断追问是否依赖上文
    private String lastUserUtterance(List<Message> messages) {
        List<String> userTexts = new ArrayList<>();
        for (Message message : messages) {
            if (message instanceof UserMessage user) {
                userTexts.add(user.getText());
            }
        }
        // 最后一条是当前这句，取它前面那条
        return userTexts.size() >= 2 ? userTexts.get(userTexts.size() - 2) : "";
    }

    // 上一条 AI 回复的尾部：AI 的建议和反问都在结尾，追问时最需要这段
    private String lastAiTail(List<Message> messages, int maxChars) {
        List<String> aiTexts = new ArrayList<>();
        for (Message message : messages) {
            if (message instanceof AssistantMessage ai) {
                aiTexts.add(ai.getText());
            }
        }
        if (aiTexts.isEmpty()) {
            return "";
        }
        String last = aiTexts.get(aiTexts.size() - 1);
        return last.length() <= maxChars ? last : last.substring(last.length() - maxChars);
    }

    // 风险≥2 时按主体选话术：用户自己 → 危机干预；身边人 → 同伴求助；引用/新闻 → 不追加
    private String crisisDirective(TurnScreenService.TurnScreen screen) {
        if (screen.risk() < 2) {
            return null;
        }
        return switch (screen.riskSubject()) {
            case SELF -> PromptManage.CRISIS_ROUND_DIRECTIVE;
            case OTHER -> PromptManage.PEER_CRISIS_DIRECTIVE;
            default -> null;
        };
    }

    // 把指令追加到 system 提示词末尾（保持只有一条 system）
    private List<Message> appendDirective(List<Message> messages, String directive) {
        if (messages.isEmpty() || !(messages.get(0) instanceof SystemMessage system)) {
            return messages;
        }
        messages.set(0, new SystemMessage(system.getText() + directive));
        return messages;
    }

    // 把参考资料拼到当前用户消息后面（最后一条一定是 appendCurrentUserMessage 加的那句）
    private List<Message> appendKnowledge(List<Message> messages, String knowledge) {
        int lastIndex = messages.size() - 1;
        if (lastIndex < 0 || !(messages.get(lastIndex) instanceof UserMessage userMessage)) {
            return messages;
        }
        messages.set(lastIndex, new UserMessage(userMessage.getText() + "\n\n" + knowledge));
        return messages;
    }

    // 乱码兜底话术：index 0 是彩蛋（10% 概率），其余从 1..n-1 均匀抽取且不与上一条重复
    private String pickCatReply() {
        int size = PromptManage.CAT_REPLIES.size();
        if (size <= 1) {
            return PromptManage.CAT_REPLIES.get(0);
        }
        if (ThreadLocalRandom.current().nextInt(100) < CAT_EGG_RATE) {
            return PromptManage.CAT_REPLIES.get(0);
        }
        // 在 size-1 里抽，再映射着跳过上一条，保证均匀且不连续重复
        int index = 1 + ThreadLocalRandom.current().nextInt(size - 1);
        if (index == lastCatIndex) {
            index = 1 + (index - 1 + 1) % (size - 1);
        }
        lastCatIndex = index;
        return PromptManage.CAT_REPLIES.get(index);
    }
}


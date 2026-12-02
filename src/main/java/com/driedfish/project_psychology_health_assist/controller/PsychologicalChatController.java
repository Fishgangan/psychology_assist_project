package com.driedfish.project_psychology_health_assist.controller;

import cn.hutool.json.JSONUtil;
import com.driedfish.project_psychology_health_assist.AIService.PsychologicalSupportService;
import com.driedfish.project_psychology_health_assist.AIService.StructOutPut;
import com.driedfish.project_psychology_health_assist.annotation.CheckSessionOwner;
import com.driedfish.project_psychology_health_assist.common.DTO.command.ConsultationSessionCreateDTO;
import com.driedfish.project_psychology_health_assist.common.DTO.command.ConsultationStreamDTO;
import com.driedfish.project_psychology_health_assist.common.DTO.command.SessionRenameDTO;
import com.driedfish.project_psychology_health_assist.common.DTO.response.SessionEmotionDTO;
import com.driedfish.project_psychology_health_assist.common.Result;
import com.driedfish.project_psychology_health_assist.common.ResultCode;
import com.driedfish.project_psychology_health_assist.service.ConsultationSessionService;
import com.driedfish.project_psychology_health_assist.util.SecurityUtils;
import com.driedfish.project_psychology_health_assist.util.SessionUtils;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.util.Map;
@Slf4j
@RestController
@RequestMapping("/api/psychological-chat")
@RequiredArgsConstructor
public class PsychologicalChatController {
    private final PsychologicalSupportService psychologicalSupportService;
    private final ConsultationSessionService consultationSessionService;
    //创建会话
    @PostMapping("/session/start")
    public Result<StructOutPut.StreamChatSession> startSession(@Valid @RequestBody ConsultationSessionCreateDTO createDTO){
        //获取当前用户
        Long userId = SecurityUtils.getUserId();
        StructOutPut.StreamChatSession session = psychologicalSupportService.startSession(userId,createDTO);

        return Result.success(session);


    }
    //流式返回聊天结果

    @CheckSessionOwner
    @PostMapping(value="/stream",produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> streamChat(@Valid @RequestBody ConsultationStreamDTO streamDTO){
        //获取当前用户
        Long userId = SecurityUtils.getUserId();
        //排查埋点：确认流式接口已经被调用，之后没日志说明没走到这里
        log.info("[TRACE-controller] 进入流式接口 sessionId={} regenerate={}",
                streamDTO.getSessionId(), streamDTO.isRegenerate());
        return psychologicalSupportService.streamPsychologicalChat(
                        streamDTO.getSessionId(), streamDTO.getUserMessage(), userId, streamDTO.isRegenerate())
                .map(fragment->{
                    return ServerSentEvent.<String>builder()
                            .event("message")
                            .data(JSONUtil.toJsonStr(Result.success(Map.of("content",fragment,"type","normal")))).build();
                })
                .concatWith(Flux.just(ServerSentEvent.<String>builder()
                        .event("done")
                        .data("{}")
                        .build()))
                //ai中途处理异常
                .onErrorResume(error->{
                    //排查埋点：能走到这里说明错误是从下游传来、且还没到 advice
                    log.info("[TRACE-controller] 流式链路异常 type={} msg={}",
                            error.getClass().getSimpleName(), error.getMessage());
                    log.error("ai中途处理异常",error);
                    return Flux.just(ServerSentEvent.<String>builder()
                        .event("error")
                        .data(JSONUtil.toJsonStr(Result.error(ResultCode.SYSTEM_ERROR)))
                        .build());});



}   
    //删除对话
    @CheckSessionOwner
    @DeleteMapping("/sessions/{sessionId}")
    public Result<String> deleteSession(@PathVariable String sessionId){
        //获取当前用户
        Long userId = SecurityUtils.getUserId();
        //删除会话
        psychologicalSupportService.deleteSession(sessionId,userId);
        return Result.success("对话删除成功");
    }


    //分页获取对话列表
    @GetMapping("/sessions")
    public Result<StructOutPut.StreamChatSessionList> getSessionList(@RequestParam(defaultValue = "1") int pageNum,
                                                                     @RequestParam(defaultValue = "10") int pageSize){
        //获取当前用户
        Long userId = SecurityUtils.getUserId();
        //获取会话列表
        StructOutPut.StreamChatSessionList sessionList = consultationSessionService.getSessionList(pageNum,pageSize,userId);
        //转换为分页结果
        return Result.success(sessionList);
    }

    //获取对话消息列表
    @CheckSessionOwner
    @GetMapping("/session/{sessionId}/messages")
    public Result<StructOutPut.StreamChatMessageList> getMessages(@PathVariable String sessionId,
                                                                  @RequestParam(defaultValue = "1") int pageNum,
                                                                  @RequestParam(defaultValue = "10") int pageSize){
        //获取当前用户
        Long userId = SecurityUtils.getUserId();
        //获取会话消息列表
        return Result.success(consultationSessionService.getMessages(sessionId,pageNum,pageSize,userId));
    }

    //会话重命名
    @CheckSessionOwner
    @PutMapping("/sessions/{sessionId}")
    public Result<String> renameSession(@PathVariable String sessionId,
                                        @Valid @RequestBody SessionRenameDTO dto){
        //获取当前用户
        Long userId = SecurityUtils.getUserId();
        //重命名会话
        String title = consultationSessionService.renameSession(SessionUtils.extractSessionId(sessionId), dto.getTitle(),userId);
        return Result.success(title);
    }

    //查看会话情绪总结（JSON）
    @CheckSessionOwner
    @GetMapping("/sessions/{sessionId}/emotion")
    public Result<SessionEmotionDTO> getSessionEmotion(@PathVariable String sessionId){
        //获取当前用户
        Long userId = SecurityUtils.getUserId();
        return Result.success(consultationSessionService.getSessionEmotion(SessionUtils.extractSessionId(sessionId), userId));
    }
}

package com.driedfish.project_psychology_health_assist.common;

import com.driedfish.project_psychology_health_assist.common.exception.BusinessException;
import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.apache.catalina.connector.ClientAbortException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import reactor.core.Exceptions;

import java.io.IOException;
import java.net.SocketException;
import java.util.stream.Collectors;

@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler {
    // 参数校验异常
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public Result<String> handleValidationException(MethodArgumentNotValidException e){
        String msg =  e.getBindingResult().getFieldErrors().stream()
                .map(FieldError::getDefaultMessage)
                .collect(Collectors.joining(", "));
        // 注意用 (code, msg) 这个重载：另一个 error(ResultCode, data) 会把 msg 放进 data，
        // 前端读 body.msg 只能看到笼统的"参数格式不正确"
        return Result.error(ResultCode.PARAM_ERROR.getCode(), msg);
    }
    //json解析异常
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public Result<?> handleMessageNotReadableException(HttpMessageNotReadableException e){
        String msg = "请求参数格式错误";
        if(e.getCause() instanceof InvalidFormatException invalidFormatException){
            if(!invalidFormatException.getPath().isEmpty()){
                String fieldName = invalidFormatException.getPath().get(0).getFieldName();
                Object value = invalidFormatException.getValue();
                msg=String.format("字段 %s ,您输入值 %s 格式错误",fieldName,value);
            }
        }
        return Result.error(ResultCode.PARAM_ERROR.getCode(), msg);
    }
    // 业务异常
    @ExceptionHandler(BusinessException.class)
    public Result<?> handleBusinessException(BusinessException e){
        //异常携带额外信息
        if(e.getData() != null){
            return Result.error(e.getCode(),e.getMessage(), e.getData());
        }else{
            return Result.error(e.getCode(),e.getMessage(), null);
        }
    }
    //IO异常处理
    @ExceptionHandler(IOException.class)
    public void handleIOException(HttpServletResponse response, HttpServletRequest request, IOException e){
        // 排查埋点：这条异常是被哪次派发触发的（REQUEST=原始请求，ERROR=内部 forward 到 /error，ASYNC=异步派发）
        log.info("[TRACE-advice] type={} committed={} dispatch={} uri={} msg={}",
                e.getClass().getSimpleName(), response.isCommitted(),
                request.getDispatcherType(), request.getRequestURI(), e.getMessage());

        if(response.isCommitted()){
            log.info("[SSE] 响应已提交，无法写回错误（多为客户端断连）。{}",e.getMessage());
            return;
        }

            log.error("出现未知IO异常",e);
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);

    }
    //兜底异常
    @ExceptionHandler(Exception.class)
    public Result<?> handleException(Exception e){
        log.error("出现未知异常",e);
        return Result.error(ResultCode.SYSTEM_ERROR);    }
}

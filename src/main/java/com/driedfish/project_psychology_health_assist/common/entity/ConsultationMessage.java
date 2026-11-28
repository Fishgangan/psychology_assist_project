package com.driedfish.project_psychology_health_assist.common.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@TableName("consultation_message")
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConsultationMessage {
    // 消息ID
    @TableId(type = IdType.AUTO)
    private Long id;

    // 会话ID
    private Long sessionId;

    // 发送者类型 1:用户 2:AI助手
    private Integer senderType;

    // 消息类型 1:文本
    private Integer messageType;

    // 消息内容
    private String content;

    // 情绪标签
    private String emotionTag;

    // 使用的AI模型
    private String aiModel;

    // 创建时间
    private LocalDateTime createdAt;


}

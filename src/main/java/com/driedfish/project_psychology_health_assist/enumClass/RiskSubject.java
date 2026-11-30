package com.driedfish.project_psychology_health_assist.enumClass;

import lombok.Getter;

// 风险主体：判断"谁"处在风险里，决定用哪套话术。
// 为什么要分：同一句"想死"，用户自己说和转述新闻/朋友，处理方式完全不同。
@Getter
public enum RiskSubject {

    SELF("self"),
    OTHER("other"),
    QUOTE("quote"),
    NONE("none");

    private final String code;

    RiskSubject(String code) {
        this.code = code;
    }

    // 模型输出的大小写/拼写会飘，认不出的一律当 NONE——解析失败不能把普通人升级成危机
    public static RiskSubject fromCode(String code) {
        if (code == null) {
            return NONE;
        }
        return switch (code.trim().toLowerCase()) {
            case "self" -> SELF;
            case "other" -> OTHER;
            case "quote" -> QUOTE;
            default -> NONE;
        };
    }
}

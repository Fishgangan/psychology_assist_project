package com.driedfish.project_psychology_health_assist.common;

public enum ResultCode {
    SUCCESS("200", "操作成功"),
    ERROR("-1", "操作错误"),
    UNAUTHORIZED("401", "暂未登录或token已经过期"),
    SYSTEM_ERROR("500", "系统错误"),


    // 参数相关错误
    PARAM_ERROR("400", "参数错误"),
    PARAM_MISSING("4001", "缺少必要参数"),
    PARAM_INVALID("4002", "参数格式不正确"),

    // 文件操作相关错误
    FILE_NOT_FOUND("5001", "文件不存在"),
    FILE_UPLOAD_FAILED("5002", "文件上传失败"),
    FILE_DELETE_FAILED("5003", "文件删除失败"),
    FILE_SIZE_EXCEEDED("5004", "文件大小超过限制"),
    FILE_TYPE_NOT_SUPPORTED("5005", "不支持的文件类型"),
    FILE_NAME_INVALID("5006", "文件名不合法"),
    FILE_CONTENT_INVALID("5007", "文件内容不合法"),
    FILE_SAVE_FAILED("5008", "文件保存失败"),

    // 业务相关错误
    BUSINESS_ERROR("6000", "业务处理失败"),
    ACCOUNT_SAME("6001", "用户名已存在"),
    USER_NOT_EXIST("6002", "用户不存在"),
    USER_DISABLED("6003", "用户已被禁用,请联系管理员"),
    PASSWORD_ERROR("6004", "密码错误"),
    PASSWORD_REPEAT("6005", "两次输入密码不一致"),
    EMAIL_SAME("6006", "邮箱已存在"),
    USER_SAME("6007", "用户已存在"),
    USER_TYPE_INVALID("6008", "用户类型无效"),
    USER_NOT_ADMIN("6009", "您不是管理员"),

    // 会话相关错误
    SESSION_ID_FORMAT_ERROR("7009", "会话ID格式错误"),
    SESSION_NOT_EXIST("7010", "会话不存在"),
    SESSION_NOT_PERMISSION("7011", "这不是您的会话"),
    // 重新生成相关
    REGENERATE_NOT_ALLOWED("7012", "这一轮已经写入长期记忆，无法重新生成"),
    NO_AI_MESSAGE_TO_REGENERATE("7013", "没有可以重新生成的回复"),
    // 管理端自我操作
    CANNOT_MODIFY_SELF("7014", "不能对自己的账号执行此操作"),




    // token相关错误
    TOKEN_INVALID("A0230", "token无效"),
    TOKEN_EXPIRED("A0231", "token已过期"),
    TOKEN_BLOCKED("A0232", "token已加入黑名单"),
    TOKEN_ACCESS_FORBIDDEN("A0233", "token已被禁止访问"),
    TOKEN_NOT_BLANKED("A0234", "token不能为空"),
    AUTHORIZED_ERROR("A0300", "访问权限异常"),
    ACCESS_UNAUTHORIZED("A0301", "访问未授权");


    private String code;
    private String msg;
    ResultCode(String code, String msg) {
        this.code = code;
        this.msg = msg;
    }
    public String getCode() {
        return code;
    }
    public String getMsg() {
        return msg;
    }
}

package com.ssm.agriculturalsystem.common.enums;

import lombok.Getter;

/**
 * 统一业务码与提示语。
 *
 * <p>约定：{@code code} 与 HTTP 语义保持一致（200 成功、400 参数问题、401/403 权限、404 未找到、500 服务端异常），
 * 由 {@code Result} 的信封承载，异常路径再由 {@code GlobalExceptionHandler} 对齐 HTTP 状态码。</p>
 *
 * <p>新增业务码时在此处追加，不要在 Controller / Service 里写裸数字。</p>
 */
@Getter
public enum ResultCode {

    // ---------------- 通用 ----------------
    SUCCESS(200, "操作成功"),
    PARAM_ERROR(400, "参数错误"),
    MISSING_PARAM(400, "缺少必要参数"),
    PARAM_TYPE_ERROR(400, "参数类型错误"),
    JSON_FORMAT_ERROR(400, "请求体格式错误，需要合法 JSON"),

    // ---------------- 数据 ----------------
    /** 通用「查不到」：用于按主键/条件查单条时的兜底。 */
    DATA_NOT_FOUND(404, "数据不存在"),
    /** 按棚屋查询无结果：区分于通用 404，提示语更贴近业务。 */
    SENSOR_NOT_FOUND(404, "没有找到传感器数据"),

    // ---------------- 用户 ----------------
    /** 按 id 查用户查不到。 */
    USER_NOT_FOUND(404, "用户不存在"),
    /** 用户名唯一索引冲突（注册/新增用户时可能出现）。 */
    USERNAME_DUPLICATE(409, "用户名已存在"),
    /** 改密码时旧密码不匹配。 */
    PASSWORD_ERROR(400, "原密码不正确"),
    /** 角色不在白名单内（见 RoleEnum）。 */
    ROLE_INVALID(400, "无效的角色"),
    /** 账号已被停用（enabled=false），后续登录接口会用到。 */
    USER_DISABLED(403, "账号已停用"),

    // ---------------- 权限（登录鉴权尚未实现，先预留给后续接口） ----------------
    UNAUTHORIZED(401, "用户未登录"),
    FORBIDDEN(403, "没有权限"),

    // ---------------- 系统 ----------------
    SERVER_ERROR(500, "服务器内部错误");

    private final Integer code;
    private final String message;

    ResultCode(Integer code, String message) {
        this.code = code;
        this.message = message;
    }
}

package com.ssm.agriculturalsystem.common;

import com.ssm.agriculturalsystem.common.enums.ResultCode;
import lombok.Data;

/**
 * 统一 API 响应信封：{@code {code, message, data}}。
 *
 * <p>正常路径 HTTP 状态恒为 200，业务结果看 {@code code}；只有异常路径由
 * {@link GlobalExceptionHandler} 用 {@code ResponseEntity} 让 HTTP 状态码与 {@code code} 对齐。</p>
 *
 * <p>构造一律走静态工厂：</p>
 * <ul>
 *   <li>成功：{@code Result.success()} / {@code Result.success(data)} / {@code Result.success(data, "自定义提示")}</li>
 *   <li>失败：{@code Result.error(ResultCode.XXX)} / {@code Result.error(ResultCode.XXX, "自定义提示")}</li>
 * </ul>
 *
 * @param <T> 业务数据类型，失败时为 null
 */
@Data
public class Result<T> {

    /** 业务码，取值见 {@link ResultCode}，与 HTTP 语义一致 */
    private Integer code;

    /** 提示信息：优先用调用方传入的自定义文案，缺省时取枚举内置文案 */
    private String message;

    /** 业务数据，失败时为 null */
    private T data;

    // ==================== 成功 ====================

    /** 成功，无返回数据（适用于新增/删除这类只需知道结果的场景）。 */
    public static <T> Result<T> success() {
        return success(null, ResultCode.SUCCESS.getMessage());
    }

    /** 成功，带返回数据，提示语用默认的「操作成功」。 */
    public static <T> Result<T> success(T data) {
        return success(data, ResultCode.SUCCESS.getMessage());
    }

    /** 成功，带返回数据 + 自定义提示语（想用枚举文案时传 {@code ResultCode.XXX.getMessage()}）。 */
    public static <T> Result<T> success(T data, String message) {
        Result<T> result = new Result<>();
        result.setCode(ResultCode.SUCCESS.getCode());
        result.setMessage(hasText(message) ? message : ResultCode.SUCCESS.getMessage());
        result.setData(data);
        return result;
    }

    /** 成功，提示语取自指定枚举（通常就是 {@link ResultCode#SUCCESS}）。 */
    public static <T> Result<T> success(T data, ResultCode resultCode) {
        return success(data, resultCode == null ? null : resultCode.getMessage());
    }

    // ==================== 失败 ====================

    /** 失败，code 与提示语全部取自枚举。 */
    public static <T> Result<T> error(ResultCode resultCode) {
        return error(resultCode, null);
    }

    /**
     * 失败，code 取自枚举，提示语可用自定义文案覆盖。
     *
     * <p>典型用法：需要拼接运行时信息时（如「缺少必要参数 houseId」），
     * 用枚举保证 code 统一，同时保留具体文案。{@code message} 为空则回落到枚举内置文案。</p>
     */
    public static <T> Result<T> error(ResultCode resultCode, String message) {
        if (resultCode == null) {
            return error(ResultCode.SERVER_ERROR.getCode(), message);
        }
        return error(resultCode.getCode(), hasText(message) ? message : resultCode.getMessage());
    }

    /** 失败，完全自定义 code 与提示语（仅在枚举未覆盖的场景下使用）。 */
    public static <T> Result<T> error(int code, String message) {
        Result<T> result = new Result<>();
        result.setCode(code);
        result.setMessage(hasText(message) ? message : ResultCode.SERVER_ERROR.getMessage());
        result.setData(null);
        return result;
    }

    /** 失败，默认 500 + 自定义提示语。 */
    public static <T> Result<T> error(String message) {
        return error(ResultCode.SERVER_ERROR.getCode(), message);
    }

    // ==================== 工具 ====================

    private static boolean hasText(String text) {
        return text != null && !text.isBlank();
    }
}

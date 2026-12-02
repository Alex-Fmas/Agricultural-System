package com.ssm.agriculturalsystem.common.exception;

import com.ssm.agriculturalsystem.common.enums.ResultCode;
import lombok.Getter;

/**
 * 业务异常：由 Controller 在「参数/组合条件校验失败」时抛出，由
 * {@code GlobalExceptionHandler} 转成 {@code Result} 并把 HTTP 状态对齐到枚举的 code。
 *
 * <p>与「查不到数据」区分：查不到是**正常的业务结果**，Controller 直接返回
 * {@code Result.error(ResultCode.XXX)}，HTTP 仍是 200；而请求本身写错了（跨度超限、
 * 时间在未来、granularity 非法）抛本异常，HTTP 变 400。</p>
 *
 * <p>本项目约定校验在 Controller，所以不要从 Service 抛它。</p>
 *
 * <p>注意：这里<strong>不</strong>再声明 message 字段——{@code RuntimeException} 已有
 * message，{@code @Getter} 再生成一个 {@code getMessage()} 会把它遮蔽掉，导致自定义提示语丢失。</p>
 */
@Getter
public class BizException extends RuntimeException {

    private final ResultCode resultCode;

    public BizException(ResultCode resultCode) {
        this(resultCode, null);
    }

    public BizException(ResultCode resultCode, String message) {
        super(message != null && !message.isBlank() ? message : resultCode.getMessage());
        this.resultCode = resultCode;
    }
}

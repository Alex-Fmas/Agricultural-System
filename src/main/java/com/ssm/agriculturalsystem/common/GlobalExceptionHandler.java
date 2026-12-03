package com.ssm.agriculturalsystem.common;

import com.ssm.agriculturalsystem.common.enums.ResultCode;
import com.ssm.agriculturalsystem.common.exception.BizException;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.Objects;

/**
 * 全局异常兜底：把框架层异常统一转成 {@link Result} 信封，避免默认的错误 JSON 结构。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * 请求体缺失或非法 JSON。
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Result<Void>> handleUnreadable(HttpMessageNotReadableException ex) {
        return ResponseEntity.badRequest().body(Result.error(ResultCode.JSON_FORMAT_ERROR));
    }

    /**
     * 缺少必要的请求参数。
     */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<Result<Void>> handleMissingParam(MissingServletRequestParameterException ex) {
        return ResponseEntity.badRequest()
                .body(Result.error(ResultCode.MISSING_PARAM, "缺少必要参数 " + ex.getParameterName()));
    }

    /**
     * 参数类型不匹配（如 houseId 传了非数字的形态）。
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<Result<Void>> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        return ResponseEntity.badRequest()
                .body(Result.error(ResultCode.PARAM_TYPE_ERROR, "参数类型错误：" + ex.getName()));
    }

    /**
     * 方法参数约束校验失败（Spring 6.1+ 内置校验，如 {@code @PathVariable @Positive}）。
     *
     * <p>不处理这个异常的话，它会被下面的兜底 {@code Exception} 吞成 500；
     * 这里取第一条约束消息（如「houseId 必须为正整数」）返回 400。</p>
     */
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<Result<Void>> handleParamValidation(HandlerMethodValidationException ex) {
        String message = ex.getAllErrors().stream()
                .map(MessageSourceResolvable::getDefaultMessage)
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(ResultCode.PARAM_ERROR.getMessage());
        return ResponseEntity.badRequest().body(Result.error(ResultCode.PARAM_ERROR, message));
    }

    /**
     * 请求体字段校验失败（{@code @RequestBody @Valid}，如 {@code @NotBlank} / {@code @Size}）。
     *
     * <p>与上面的 {@link HandlerMethodValidationException} 是两条路径：前者管路径/查询参数，
     * 这里管 JSON body 的字段约束。同样必须显式处理，否则会被兜底吞成 500。</p>
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Result<Void>> handleBodyValidation(MethodArgumentNotValidException ex) {
        FieldError fieldError = ex.getBindingResult().getFieldError();
        String message = (fieldError == null || fieldError.getDefaultMessage() == null)
                ? ResultCode.PARAM_ERROR.getMessage()
                : fieldError.getDefaultMessage();
        return ResponseEntity.badRequest().body(Result.error(ResultCode.PARAM_ERROR, message));
    }

    /**
     * 业务异常：Controller 主动抛出的参数/组合条件校验失败。
     *
     * <p>HTTP 状态取枚举 code（400 → HTTP 400）；code 不在 4xx/5xx 范围时回落 400，
     * 避免出现 200 却在异常通道里的怪异情况。</p>
     */
    @ExceptionHandler(BizException.class)
    public ResponseEntity<Result<Void>> handleBiz(BizException ex) {
        ResultCode resultCode = ex.getResultCode();
        HttpStatus status = HttpStatus.resolve(resultCode.getCode());
        if (status == null || !(status.is4xxClientError() || status.is5xxServerError())) {
            status = HttpStatus.BAD_REQUEST;
        }
        return ResponseEntity.status(status).body(Result.error(resultCode, ex.getMessage()));
    }

    /**
     * 方法级鉴权失败（{@code @PreAuthorize} 抛出的 {@link AccessDeniedException}）。
     *
     * <p>必须显式处理：它发生在 Controller 方法调用处，会被下面的 {@code Exception} 兜底吞成 500，
     * 而 Security 的 {@code AccessDeniedHandler} 只处理过滤器层的拒绝——两层都要覆盖，
     * 否则「权限不足」会变成「服务器内部错误」。</p>
     */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Result<Void>> handleAccessDenied(AccessDeniedException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Result.error(ResultCode.FORBIDDEN));
    }

    /**
     * 兜底：未预期的异常，返回 500，不向客户端泄露堆栈。
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Result<Void>> handleUnexpected(Exception ex) {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Result.error(ResultCode.SERVER_ERROR));
    }
}

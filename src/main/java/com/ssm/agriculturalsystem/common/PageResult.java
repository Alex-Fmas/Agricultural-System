package com.ssm.agriculturalsystem.common;

import java.util.List;

/**
 * 分页结果信封，配合 {@link Result} 使用：{@code Result<PageResult<T>>}。
 *
 * @param total 满足条件的总条数（用于前端算总页数）
 * @param page  当前页码，从 1 开始
 * @param size  每页条数
 * @param list  当前页数据
 */
public record PageResult<T>(long total, int page, int size, List<T> list) {
}

package com.github.paicoding.forum.api.model.vo;

import com.github.paicoding.forum.api.model.vo.constants.StatusEnum;
import lombok.Data;

import java.io.Serializable;

/**
 * 统一接口响应封装对象
 * <p>
 * 所有 REST 接口统一返回该结构，序列化后的 JSON 形如：
 * <pre>
 * {
 *   "status": {"code": 0, "msg": "OK"},
 *   "result": 业务数据
 * }
 * </pre>
 * status.code 为 0 表示成功，非 0 为业务错误码（见 {@link StatusEnum}）；
 * 业务数据放在 result 中，类型由泛型 T 指定，失败时通常为 null
 *
 * @author XuYifei
 * @date 2024-07-12
 */
@Data
public class ResVo<T> implements Serializable {
    private static final long serialVersionUID = -510306209659393854L;
    /**
     * 响应状态：业务状态码 code + 描述信息 msg
     */
    protected Status status;

    /**
     * 业务数据，成功时返回，失败时一般为 null
     */
    protected T result;


    public ResVo() {
    }

    /**
     * 构造失败响应，直接指定状态
     *
     * @param status 错误状态，包含业务错误码和描述信息
     */
    public ResVo(Status status) {
        this.status = status;
    }

    /**
     * 构造成功响应，状态固定为 {@link StatusEnum#SUCCESS}
     *
     * @param t 业务数据
     */
    public ResVo(T t) {
        status = Status.newStatus(StatusEnum.SUCCESS);
        this.result = t;
    }

    /**
     * 成功响应的快捷工厂方法
     *
     * @param t 业务数据
     * @return 状态为 SUCCESS 的响应对象
     */
    public static <T> ResVo<T> ok(T t) {
        return new ResVo<T>(t);
    }

    /**
     * 失败响应的快捷工厂方法，支持用参数填充 {@link StatusEnum} 错误描述中的 %s 占位符
     *
     * @param status 错误码枚举
     * @param args 填充 %s 占位符的参数，无占位符时可不传
     * @return 状态为指定错误码的响应对象
     */
    @SuppressWarnings("unchecked")
    public static <T> ResVo<T> fail(StatusEnum status, Object... args) {
        return new ResVo<>(com.github.paicoding.forum.api.model.vo.Status.newStatus(status, args));
    }

    /**
     * 失败响应的快捷工厂方法，直接使用已构建好的状态对象
     *
     * @param status 错误状态
     * @return 状态为指定错误码的响应对象
     */
    public static <T> ResVo<T> fail(Status status) {
        return new ResVo<>(status);
    }
}

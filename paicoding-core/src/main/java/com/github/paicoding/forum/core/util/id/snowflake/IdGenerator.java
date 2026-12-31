package com.github.paicoding.forum.core.util.id.snowflake;

/**
 * 雪花 ID 生成器接口：定义「取下一个 id」的方法，供不同算法实现替换。
 *
 * @author XuYifei
 * @date 2024-07-12
 */
public interface IdGenerator {
    /**
     * 生成分布式id
     *
     * @return
     */
    Long nextId();
}

package com.github.paicoding.forum.core.cache.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 缓存注解：标记缓存对象中作为 value 的字段。
 *
 * @author xuyifei
 */
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
public @interface CacheValue {
    boolean value() default true;
}

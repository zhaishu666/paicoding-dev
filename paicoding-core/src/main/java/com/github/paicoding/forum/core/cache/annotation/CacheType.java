package com.github.paicoding.forum.core.cache.annotation;

import com.github.paicoding.forum.api.model.enums.cache.CacheTypeEnum;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 缓存注解：标记某个类是可缓存类型，值指定 CacheTypeEnum（声明缓存 key 前缀）。
 *
 * @author xuyifei
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface CacheType {

    CacheTypeEnum value();

}

package com.github.paicoding.forum.core.util;

/**
 * 数字小工具：判断 Long/Integer 是否为空或 0、是否大于 0。
 *
 * @author XuYifei
 * @date 2024-07-12
 */
public class NumUtil {

    public static boolean nullOrZero(Long num) {
        return num == null || num == 0L;
    }

    public static boolean nullOrZero(Integer num) {
        return num == null || num == 0;
    }

    public static boolean upZero(Long num) {
        return num != null && num > 0;
    }

    public static boolean upZero(Integer num) {
        return num != null && num > 0;
    }
}

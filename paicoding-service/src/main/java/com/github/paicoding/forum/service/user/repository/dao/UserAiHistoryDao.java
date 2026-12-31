package com.github.paicoding.forum.service.user.repository.dao;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.github.paicoding.forum.service.user.repository.entity.UserAiHistoryDO;
import com.github.paicoding.forum.service.user.repository.mapper.UserAiHistoryMapper;
import org.springframework.stereotype.Repository;

import jakarta.annotation.Resource;

/**
 * 用户 AI 历史记录表（user_ai_history）数据访问：仅继承 MyBatis-Plus 通用 CRUD，暂无自定义查询。
 */
@Repository
public class UserAiHistoryDao extends ServiceImpl<UserAiHistoryMapper, UserAiHistoryDO> {

    @Resource
    private UserAiHistoryMapper userAiHistoryMapper;
}


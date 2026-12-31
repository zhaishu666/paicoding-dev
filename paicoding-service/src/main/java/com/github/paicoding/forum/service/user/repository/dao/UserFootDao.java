package com.github.paicoding.forum.service.user.repository.dao;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.github.paicoding.forum.api.model.enums.DocumentTypeEnum;
import com.github.paicoding.forum.api.model.enums.PraiseStatEnum;
import com.github.paicoding.forum.api.model.vo.PageParam;
import com.github.paicoding.forum.api.model.vo.user.dto.ArticleFootCountDTO;
import com.github.paicoding.forum.api.model.vo.user.dto.SimpleUserInfoDTO;
import com.github.paicoding.forum.api.model.vo.user.dto.UserFootStatisticDTO;
import com.github.paicoding.forum.service.user.repository.entity.UserFootDO;
import com.github.paicoding.forum.service.user.repository.mapper.UserFootMapper;
import org.springframework.stereotype.Repository;
import org.springframework.util.CollectionUtils;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 用户足迹表（user_foot）数据访问：点赞/收藏/阅读/评论等互动状态的单条查询、批量点赞数（GROUP BY）、登录用户已赞集合、文章互动计数统计。
 * 一行 (user_id, document_id, document_type) 表示一个用户对某篇文章/某条评论的互动。
 *
 * @author XuYifei
 * @date 2024-07-12
 */
@Repository
public class UserFootDao extends ServiceImpl<UserFootMapper, UserFootDO> {
    public UserFootDO getByDocumentAndUserId(Long documentId, Integer type, Long userId) {
        LambdaQueryWrapper<UserFootDO> query = Wrappers.lambdaQuery();
        query.eq(UserFootDO::getDocumentId, documentId)
                .eq(UserFootDO::getDocumentType, type)
                .eq(UserFootDO::getUserId, userId);
        return baseMapper.selectOne(query);
    }


    public Map<Long, Integer> countCommentPraiseBatch(Collection<Long> commentIds){
        if(CollectionUtils.isEmpty(commentIds)) return Collections.emptyMap();
        QueryWrapper<UserFootDO> qw = new QueryWrapper<>();
        //如果数据库改字段编译时不会报错,这里需要注意
        qw.select("document_id AS commentId", "COUNT(*) AS cnt")
                .eq("document_type", DocumentTypeEnum.COMMENT.getCode())
                .eq("praise_stat", PraiseStatEnum.PRAISE.getCode())  //注意:没有点赞的评论不会被查到
                .in("document_id", commentIds)
                .groupBy("document_id");
        Map<Long, Integer> result = new HashMap<>();
        for(Map<String, Object> row : baseMapper.selectMaps(qw)){
            //先转成Number,防止直接强转成(long)或者其它类型时抛ClassCastException
            result.put(((Number)row.get("commentId")).longValue(),
                    ((Number)row.get("cnt")).intValue());
        }
        return result;
    }

    public Set<Long> listPraisedCommentIds(Long userId, Collection<Long> commentIds){
        if(userId == null || CollectionUtils.isEmpty(commentIds)) return Collections.emptySet();
        return lambdaQuery()
                .select(UserFootDO::getDocumentId)
                .eq(UserFootDO::getUserId, userId)
                .eq(UserFootDO::getDocumentType, DocumentTypeEnum.COMMENT.getCode())
                .eq(UserFootDO::getPraiseStat, PraiseStatEnum.PRAISE.getCode())
                .in(UserFootDO::getDocumentId, commentIds)
                .list().stream().map(UserFootDO::getDocumentId).collect(Collectors.toSet());
    }

    public List<SimpleUserInfoDTO> listDocumentPraisedUsers(Long documentId, Integer type, int size) {
        return baseMapper.listSimpleUserInfosByArticleId(documentId, type, size);
    }

    /**
     * 查询用户收藏的文章列表
     *
     * @param userId
     * @param pageParam
     * @return
     */
    public List<Long> listCollectedArticlesByUserId(Long userId, PageParam pageParam) {
        return baseMapper.listCollectedArticlesByUserId(userId, pageParam);
    }


    /**
     * 查询用户阅读的文章列表
     *
     * @param userId
     * @param pageParam
     * @return
     */
    public List<Long> listReadArticleByUserId(Long userId, PageParam pageParam) {
        return baseMapper.listReadArticleByUserId(userId, pageParam);
    }

    /**
     * 查询文章计数信息
     *
     * @param articleId
     * @return
     */
    public ArticleFootCountDTO countArticleByArticleId(Long articleId) {
        return baseMapper.countArticleByArticleId(articleId);
    }

    /**
     * 查询作者的文章统计
     *
     * @param author
     * @return
     */
    public ArticleFootCountDTO countArticleByUserId(Long author) {
        // 统计收藏、点赞数
        ArticleFootCountDTO count = baseMapper.countArticleByUserId(author);
        Optional.ofNullable(count).ifPresent(s -> s.setReadCount(baseMapper.countArticleReadsByUserId(author)));
        return count;
    }

    /**
     * 查询评论的点赞数
     *
     * @param commentId
     * @return
     */
    public Long countCommentPraise(Long commentId) {
        return lambdaQuery()
                .eq(UserFootDO::getDocumentId, commentId)
                .eq(UserFootDO::getDocumentType, DocumentTypeEnum.COMMENT.getCode())
                .eq(UserFootDO::getPraiseStat, PraiseStatEnum.PRAISE.getCode())
                .count();
    }

    public UserFootStatisticDTO getFootCount() {
        return baseMapper.getFootCount();

    }
}

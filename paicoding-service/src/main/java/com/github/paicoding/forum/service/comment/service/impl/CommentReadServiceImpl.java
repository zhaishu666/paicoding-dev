package com.github.paicoding.forum.service.comment.service.impl;

import com.baomidou.mybatisplus.core.toolkit.CollectionUtils;
import com.github.paicoding.forum.api.model.context.ReqInfoContext;
import com.github.paicoding.forum.api.model.exception.ForumException;
import com.github.paicoding.forum.api.model.vo.PageParam;
import com.github.paicoding.forum.api.model.vo.comment.dto.BaseCommentDTO;
import com.github.paicoding.forum.api.model.vo.comment.dto.SubCommentDTO;
import com.github.paicoding.forum.api.model.vo.comment.dto.TopCommentDTO;
import com.github.paicoding.forum.api.model.vo.user.dto.BaseUserInfoDTO;
import com.github.paicoding.forum.service.comment.converter.CommentConverter;
import com.github.paicoding.forum.service.comment.repository.dao.CommentDao;
import com.github.paicoding.forum.service.comment.repository.entity.CommentDO;
import com.github.paicoding.forum.service.comment.service.CommentReadService;
import com.github.paicoding.forum.service.statistics.service.CountService;
import com.github.paicoding.forum.service.user.service.UserFootService;
import com.github.paicoding.forum.service.user.service.UserService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 评论Service
 *
 * @author XuYifei
 * @date 2024-07-12
 */
@Service
public class CommentReadServiceImpl implements CommentReadService {

    @Autowired
    private CommentDao commentDao;

    @Autowired
    private UserService userService;

    @Autowired
    private CountService countService;

    @Autowired
    private UserFootService userFootService;

    @Override
    public CommentDO queryComment(Long commentId) {
        return commentDao.getById(commentId);
    }

    @Override
    public List<TopCommentDTO> getArticleComments(Long articleId, PageParam page) {
        // 1.查询一级评论
        List<CommentDO> comments = commentDao.listTopCommentList(articleId, page);
        if (CollectionUtils.isEmpty(comments)) {
            return Collections.emptyList();
        }
        // map 存 commentId -> 评论
        Map<Long, TopCommentDTO> topComments = comments.stream().collect(Collectors.toMap(CommentDO::getId, CommentConverter::toTopDto));

        // 2.查询非一级评论
        List<CommentDO> subComments = commentDao.listSubCommentIdMappers(articleId, topComments.keySet());

        // 3.构建一级评论的子评论
        buildCommentRelation(subComments, topComments);

        // 4.挑出需要返回的数据，排序，并补齐对应的用户信息，最后排序返回
        List<BaseCommentDTO> all = new ArrayList<>();
        List<TopCommentDTO> result = new ArrayList<>(comments.size());
        comments.forEach(comment -> {
            TopCommentDTO dto = topComments.get(comment.getId());
            all.add(dto);
            all.addAll(dto.getChildComments());
            result.add(dto);
        });

        fillCommentInfos(all); //一次性填充所有评论

        // 返回结果根据时间进行排序
        result.forEach(dto -> Collections.sort(dto.getChildComments()));
        Collections.sort(result);
        return result;
    }

    /**
     * 构建父子评论关系
     */
    private void buildCommentRelation(List<CommentDO> subComments, Map<Long, TopCommentDTO> topComments) {
        Map<Long, SubCommentDTO> subCommentMap = subComments.stream().collect(Collectors.toMap(CommentDO::getId, CommentConverter::toSubDto));
        subComments.forEach(comment -> {
            TopCommentDTO top = topComments.get(comment.getTopCommentId());
            if (top == null) {
                return;
            }
            SubCommentDTO sub = subCommentMap.get(comment.getId());
            top.getChildComments().add(sub);
            if (Objects.equals(comment.getTopCommentId(), comment.getParentCommentId())) {
                return;
            }

            SubCommentDTO parent = subCommentMap.get(comment.getParentCommentId());
            sub.setParentContent(parent == null ? "~~已删除~~" : parent.getCommentContent());
        });
    }


    private void fillCommentInfos(List<BaseCommentDTO> comments){
        if(comments.isEmpty()) return;
        Long loginUserId = ReqInfoContext.getReqInfo().getUserId();

        Set<Long> userIds = comments.stream().map(BaseCommentDTO::getUserId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, BaseUserInfoDTO> userMap = Collections.emptyMap();

        if(!userIds.isEmpty()) {
            try {
                userMap = userService.batchQueryBasicUserInfo(userIds).stream()
                        .collect(Collectors.toMap(BaseUserInfoDTO::getUserId, Function.identity(), (a, b) -> a)); //遇到重复key时选a
            } catch (ForumException ignore) {
                /* 全不存在/已注销 → 全走默认用户 */
                userMap = Collections.emptyMap();
            }
        }

            Set<Long> commentIds = comments.stream().map(BaseCommentDTO::getCommentId).collect(Collectors.toSet());

            Map<Long, Integer> praiseMap = countService.batchQueryCommentPraiseCount(commentIds);
            Set<Long> praiseIds = loginUserId == null
                    ? Collections.emptySet()
                    : userFootService.listPraisedCommentIds(loginUserId, commentIds);

            for(BaseCommentDTO c : comments){
                BaseUserInfoDTO u = userMap.get(c.getUserId());
                if(u == null){
                    c.setUserName("默认用户");
                    c.setUserPhoto("");
                }else {
                    c.setUserName(u.getUserName());
                    c.setUserPhoto(u.getPhoto());
                }
                if (c instanceof TopCommentDTO) {
                    ((TopCommentDTO) c).setCommentCount(((TopCommentDTO) c).getChildComments().size());
                }
                c.setPraiseCount(praiseMap.getOrDefault(c.getCommentId(), 0)); //为因为0赞而未被查到的评论补0
                c.setPraised(praiseIds.contains(c.getCommentId()));
            }
    }

    /**
     * 查询回帖最多的评论
     *
     * @param articleId
     * @return
     */
    @Override
    public TopCommentDTO queryHotComment(Long articleId) {
        CommentDO comment = commentDao.getHotComment(articleId);
        if (comment == null) {
            return null;
        }

        TopCommentDTO result = CommentConverter.toTopDto(comment);
        // 查询子评论
        List<CommentDO> subComments = commentDao.listSubCommentIdMappers(articleId, Collections.singletonList(comment.getId()));
        List<SubCommentDTO> subs = subComments.stream().map(CommentConverter::toSubDto).collect(Collectors.toList());
        result.setChildComments(subs);

        // 填充评论信息
        List<BaseCommentDTO> all = new ArrayList<>();
        all.add(result);
        all.addAll(subs);
        fillCommentInfos(all);
        Collections.sort(subs);
        return result;
    }

    @Override
    public int queryCommentCount(Long articleId) {
        return commentDao.commentCount(articleId);
    }
}

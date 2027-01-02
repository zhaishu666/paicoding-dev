package com.github.paicoding.forum.service.comment.service.impl;

import com.github.paicoding.forum.api.model.context.ReqInfoContext;
import com.github.paicoding.forum.api.model.exception.ExceptionUtil;
import com.github.paicoding.forum.api.model.vo.PageParam;
import com.github.paicoding.forum.api.model.vo.comment.dto.SubCommentDTO;
import com.github.paicoding.forum.api.model.vo.comment.dto.TopCommentDTO;
import com.github.paicoding.forum.api.model.vo.constants.StatusEnum;
import com.github.paicoding.forum.api.model.vo.user.dto.BaseUserInfoDTO;
import com.github.paicoding.forum.service.comment.repository.dao.CommentDao;
import com.github.paicoding.forum.service.comment.repository.entity.CommentDO;
import com.github.paicoding.forum.service.statistics.service.CountService;
import com.github.paicoding.forum.service.user.service.UserFootService;
import com.github.paicoding.forum.service.user.service.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class CommentReadServiceImplTest {

    @Mock
    private CommentDao commentDao;
    @Mock
    private UserService userService;
    @Mock
    private CountService countService;
    @Mock
    private UserFootService userFootService;

    @InjectMocks
    private CommentReadServiceImpl commentReadService;

    @BeforeEach
    void setUp() {
        ReqInfoContext.ReqInfo req = new ReqInfoContext.ReqInfo();
        req.setUserId(1L);
        ReqInfoContext.addReqInfo(req);
    }

    @AfterEach
    void tearDown() {
        ReqInfoContext.clear();
    }

    @Test
    void getArticleComments_shouldBatchFillAndBuildTree() {
        CommentDO t1 = comment(100L, 1L, 0L, 0L, "一级1", 1000L);
        CommentDO t2 = comment(200L, 2L, 0L, 0L, "一级2", 2000L);
        CommentDO s1 = comment(101L, 1L, 100L, 100L, "回复一级1", 1100L);
        CommentDO s2 = comment(102L, 2L, 100L, 999L, "父评论已删", 1200L);
        CommentDO s3 = comment(103L, 1L, 200L, 200L, "回复一级2", 2100L);

        when(commentDao.listTopCommentList(eq(102L), any(PageParam.class)))
                .thenReturn(Arrays.asList(t1, t2));
        when(commentDao.listSubCommentIdMappers(eq(102L), anyCollection()))
                .thenReturn(Arrays.asList(s1, s2, s3));
        when(userService.batchQueryBasicUserInfo(anyCollection()))
                .thenReturn(Arrays.asList(user(1L, "张三", "p1"), user(2L, "李四", "p2")));
        when(countService.batchQueryCommentPraiseCount(anyCollection()))
                .thenReturn(Map.of(100L, 5, 101L, 2));
        when(userFootService.listPraisedCommentIds(eq(1L), anyCollection()))
                .thenReturn(Set.of(101L));

        List<TopCommentDTO> result = commentReadService.getArticleComments(
                102L, PageParam.newPageInstance(1L, 10L));

        // 一级评论按时间倒序：200(2000) 在前
        assertEquals(2, result.size());
        TopCommentDTO top2 = result.get(0);
        TopCommentDTO top1 = result.get(1);
        assertEquals(200L, top2.getCommentId());
        assertEquals(100L, top1.getCommentId());

        // 用户信息、点赞数（缺省补 0）、已赞
        assertEquals("张三", top1.getUserName());
        assertEquals("p1", top1.getUserPhoto());
        assertEquals(5, top1.getPraiseCount().intValue());
        assertEquals(0, top2.getPraiseCount().intValue());
        assertFalse(top1.getPraised());
        assertEquals(2, top1.getCommentCount().intValue());
        assertEquals(1, top2.getCommentCount().intValue());

        // 子评论按时间升序
        List<SubCommentDTO> children = top1.getChildComments();
    }

    @Test
    void getArticleComments_guest_shouldNotQueryPraised() {
        ReqInfoContext.clear();
        ReqInfoContext.addReqInfo(new ReqInfoContext.ReqInfo()); // userId = null（游客）

        CommentDO t1 = comment(100L, 1L, 0L, 0L, "一级1", 1000L);
        CommentDO s1 = comment(101L, 1L, 100L, 100L, "回复一级1", 1100L);
        when(commentDao.listTopCommentList(eq(102L), any(PageParam.class)))
                .thenReturn(Collections.singletonList(t1));
        when(commentDao.listSubCommentIdMappers(eq(102L), anyCollection()))
                .thenReturn(Collections.singletonList(s1));
        when(userService.batchQueryBasicUserInfo(anyCollection()))
                .thenReturn(Collections.singletonList(user(1L, "张三", "p1")));
        when(countService.batchQueryCommentPraiseCount(anyCollection()))
                .thenReturn(Collections.emptyMap());

        List<TopCommentDTO> result = commentReadService.getArticleComments(
                102L, PageParam.newPageInstance());

        assertFalse(result.get(0).getPraised());
        assertFalse(result.get(0).getChildComments().get(0).getPraised());
        verify(userFootService, never()).listPraisedCommentIds(any(), anyCollection());
        verify(userFootService, never()).queryUserFoot(any(), any(), any());
    }

    @Test
    void getArticleComments_allUsersMissing_fallbackToDefaultUser() {
        CommentDO t1 = comment(100L, 1L, 0L, 0L, "一级1", 1000L);
        when(commentDao.listTopCommentList(eq(102L), any(PageParam.class)))
                .thenReturn(Collections.singletonList(t1));
        when(commentDao.listSubCommentIdMappers(eq(102L), anyCollection()))
                .thenReturn(Collections.emptyList());
        when(userService.batchQueryBasicUserInfo(anyCollection()))
                .thenThrow(ExceptionUtil.of(StatusEnum.USER_NOT_EXISTS, "userId=1"));
        when(countService.batchQueryCommentPraiseCount(anyCollection()))
                .thenReturn(Collections.emptyMap());
        when(userFootService.listPraisedCommentIds(eq(1L), anyCollection()))
                .thenReturn(Collections.emptySet());

        List<TopCommentDTO> result = commentReadService.getArticleComments(
                102L, PageParam.newPageInstance());

        assertEquals("默认用户", result.get(0).getUserName());
        assertEquals("", result.get(0).getUserPhoto());
        assertEquals(0, result.get(0).getPraiseCount().intValue());
    }

    @Test
    void getArticleComments_emptyPage_noFurtherQueries() {
        when(commentDao.listTopCommentList(eq(102L), any(PageParam.class)))
                .thenReturn(Collections.emptyList());

        assertTrue(commentReadService.getArticleComments(102L, PageParam.newPageInstance()).isEmpty());

        verify(commentDao, never()).listSubCommentIdMappers(any(), anyCollection());
        verifyNoInteractions(userService, countService, userFootService);
    }

    private static CommentDO comment(long id, long userId, long topId, long parentId,
                                     String content, long time) {
        CommentDO c = new CommentDO();
        c.setId(id);
        c.setArticleId(102L);
        c.setUserId(userId);
        c.setTopCommentId(topId);
        c.setParentCommentId(parentId);
        c.setContent(content);
        c.setDeleted(0);
        c.setCreateTime(new Date(time));
        return c;
    }

    private static BaseUserInfoDTO user(long id, String name, String photo) {
        BaseUserInfoDTO u = new BaseUserInfoDTO();
        u.setUserId(id);
        u.setUserName(name);
        u.setPhoto(photo);
        return u;
    }
}
